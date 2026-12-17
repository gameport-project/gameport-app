//! Fetches one Steam depot chunk from a CDN server over HTTP or HTTPS, decrypts it with the depot key,
//! decompresses it (VZstd, VZip/LZMA or PKZip), checks its Adler-32 and writes it into the
//! target file at the chunk's offset, all without handing the data to the JVM.
//!
//! Called from the depot downloader built into `core/steam` (`NativeChunk.fetch`) once per chunk on its
//! download workers. Connections are kept alive per thread and per host.
//!
//! Adapted from the native chunk path of WinlatorXR's depot downloader (GPLv3).

use std::collections::BTreeSet;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::RwLock;
use std::cell::RefCell;
use std::collections::HashMap;
use std::fs::OpenOptions;
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpStream, ToSocketAddrs};
use std::os::unix::fs::FileExt;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Arc, OnceLock};
use std::time::Duration;

use aes::cipher::block_padding::Pkcs7;
use aes::cipher::generic_array::GenericArray;
use aes::cipher::{BlockDecrypt, BlockDecryptMut, KeyInit, KeyIvInit};
use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE};
use jni::JNIEnv;

/// Network failure (connect, read, timeout, malformed response)
const ERR_NET: jint = -1;
/// The data did not decrypt, decompress or match its checksum
const ERR_DATA: jint = -2;
/// The target file could not be written
const ERR_FILE: jint = -3;
/// Bad arguments or an internal error
const ERR_INTERNAL: jint = -4;
/// A non-200 HTTP status is returned as -(1000 + status)
const ERR_HTTP_BASE: jint = -1000;

const CONNECT_TIMEOUT: Duration = Duration::from_secs(10);
const IO_TIMEOUT: Duration = Duration::from_secs(30);

enum Fail {
    Net(String),
    Http(u16),
    Data(String),
    File(String),
}

/// A plain TCP or a TLS stream
trait Stream: Read + Write {}
impl<T: Read + Write> Stream for T {}

type Conn = BufReader<Box<dyn Stream>>;

thread_local! {
    static CONNS: RefCell<HashMap<(String, u16, bool), Conn>> = RefCell::new(HashMap::new());
    static BODY: RefCell<Vec<u8>> = RefCell::new(Vec::new());
    static OUT: RefCell<Vec<u8>> = RefCell::new(Vec::new());
    static ZSTD: RefCell<Option<zstd::bulk::Decompressor<'static>>> = RefCell::new(None);
    static LAST_ERROR: RefCell<String> = RefCell::new(String::new());
}

fn net<E: std::fmt::Display>(e: E) -> Fail {
    Fail::Net(e.to_string())
}

fn tls_config() -> Arc<rustls::ClientConfig> {
    static CONFIG: OnceLock<Arc<rustls::ClientConfig>> = OnceLock::new();
    CONFIG
        .get_or_init(|| {
            let roots = rustls::RootCertStore { roots: webpki_roots::TLS_SERVER_ROOTS.to_vec() };
            let config = rustls::ClientConfig::builder_with_provider(Arc::new(rustls::crypto::ring::default_provider()))
                .with_safe_default_protocol_versions()
                .expect("TLS protocol versions")
                .with_root_certificates(roots)
                .with_no_client_auth();
            Arc::new(config)
        })
        .clone()
}

fn connect(host: &str, port: u16, https: bool) -> Result<Conn, Fail> {
    let addrs = (host, port)
        .to_socket_addrs()
        .map_err(|e| Fail::Net(format!("resolve {host}: {e}")))?;
    let mut last = String::from("no address");
    for addr in addrs {
        match TcpStream::connect_timeout(&addr, CONNECT_TIMEOUT) {
            Ok(s) => {
                let _ = s.set_read_timeout(Some(IO_TIMEOUT));
                let _ = s.set_write_timeout(Some(IO_TIMEOUT));
                let _ = s.set_nodelay(true);
                let stream: Box<dyn Stream> = if https {
                    let name = rustls::pki_types::ServerName::try_from(host.to_string())
                        .map_err(|e| Fail::Net(format!("server name {host}: {e}")))?;
                    let tls = rustls::ClientConnection::new(tls_config(), name)
                        .map_err(|e| Fail::Net(format!("TLS {host}: {e}")))?;
                    Box::new(rustls::StreamOwned::new(tls, s))
                } else {
                    Box::new(s)
                };
                return Ok(BufReader::with_capacity(256 * 1024, stream));
            }
            Err(e) => last = e.to_string(),
        }
    }
    Err(Fail::Net(format!("connect {host}:{port}: {last}")))
}

fn read_line(conn: &mut Conn, line: &mut String) -> Result<(), Fail> {
    line.clear();
    let n = conn.read_line(line).map_err(net)?;
    if n == 0 {
        return Err(Fail::Net("connection closed".into()));
    }
    Ok(())
}

/// Sends one GET and reads the whole body into `body`. Returns whether the connection can be reused.
fn get(conn: &mut Conn, host: &str, path: &str, body: &mut Vec<u8>) -> Result<bool, Fail> {
    let req = format!(
        "GET {path} HTTP/1.1\r\nHost: {host}\r\nUser-Agent: Valve/Steam HTTP Client 1.0\r\nAccept: */*\r\nConnection: keep-alive\r\n\r\n"
    );
    conn.get_mut().write_all(req.as_bytes()).map_err(net)?;
    conn.get_mut().flush().map_err(net)?;

    let mut line = String::new();
    read_line(conn, &mut line)?;
    let mut parts = line.split_whitespace();
    let version = parts.next().unwrap_or("");
    let status: u16 = parts
        .next()
        .and_then(|s| s.parse().ok())
        .ok_or_else(|| Fail::Net(format!("bad status line {:?}", line.trim_end())))?;

    let mut content_length: Option<usize> = None;
    let mut chunked = false;
    let mut keep_alive = version != "HTTP/1.0";
    loop {
        read_line(conn, &mut line)?;
        let l = line.trim_end();
        if l.is_empty() {
            break;
        }
        if let Some((k, v)) = l.split_once(':') {
            let v = v.trim().to_ascii_lowercase();
            match k.trim().to_ascii_lowercase().as_str() {
                "content-length" => content_length = v.parse().ok(),
                "transfer-encoding" => chunked = v.contains("chunked"),
                "connection" => {
                    if v.contains("close") {
                        keep_alive = false;
                    } else if v.contains("keep-alive") {
                        keep_alive = true;
                    }
                }
                _ => {}
            }
        }
    }

    // The body of an error is not needed, and the connection is dropped rather than drained
    if status != 200 {
        return Err(Fail::Http(status));
    }

    body.clear();
    if chunked {
        loop {
            read_line(conn, &mut line)?;
            let size_str = line.trim_end().split(';').next().unwrap_or("").trim();
            let size = usize::from_str_radix(size_str, 16)
                .map_err(|_| Fail::Net(format!("bad chunk size {size_str:?}")))?;
            if size == 0 {
                // Trailers, then the blank line
                loop {
                    read_line(conn, &mut line)?;
                    if line.trim_end().is_empty() {
                        break;
                    }
                }
                break;
            }
            let start = body.len();
            body.resize(start + size, 0);
            conn.read_exact(&mut body[start..]).map_err(net)?;
            read_line(conn, &mut line)?;
        }
    } else if let Some(n) = content_length {
        body.resize(n, 0);
        conn.read_exact(&mut body[..]).map_err(net)?;
    } else {
        conn.read_to_end(body).map_err(net)?;
        keep_alive = false;
    }
    Ok(keep_alive)
}

/// GET over a kept-alive connection for this thread and host, or a new one. A kept connection the
/// server has since closed fails before a status line arrives, so that case is retried once on a new one.
fn fetch_body(host: &str, port: u16, https: bool, path: &str, body: &mut Vec<u8>) -> Result<(), Fail> {
    let key = (host.to_string(), port, https);
    let cached = CONNS.with(|c| c.borrow_mut().remove(&key));
    if let Some(mut conn) = cached {
        match get(&mut conn, host, path, body) {
            Ok(keep) => {
                if keep {
                    CONNS.with(|c| c.borrow_mut().insert(key, conn));
                }
                return Ok(());
            }
            Err(Fail::Net(_)) => {}
            Err(e) => return Err(e),
        }
    }
    let mut conn = connect(host, port, https)?;
    let keep = get(&mut conn, host, path, body)?;
    if keep {
        CONNS.with(|c| c.borrow_mut().insert(key, conn));
    }
    Ok(())
}

/// The first 16 bytes are the IV encrypted with AES-256-ECB; the rest is AES-256-CBC with PKCS#7.
fn decrypt<'a>(key: &[u8], data: &'a mut [u8]) -> Result<&'a [u8], Fail> {
    if key.len() != 32 {
        return Err(Fail::Data(format!("depot key is {} bytes", key.len())));
    }
    if data.len() < 32 || (data.len() - 16) % 16 != 0 {
        return Err(Fail::Data(format!("encrypted chunk is {} bytes", data.len())));
    }
    let ecb = aes::Aes256::new(GenericArray::from_slice(key));
    let mut iv = GenericArray::clone_from_slice(&data[..16]);
    ecb.decrypt_block(&mut iv);
    let cbc = cbc::Decryptor::<aes::Aes256>::new(GenericArray::from_slice(key), &iv);
    cbc.decrypt_padded_mut::<Pkcs7>(&mut data[16..])
        .map(|pt| &*pt)
        .map_err(|_| Fail::Data("bad padding (wrong depot key?)".into()))
}

fn le32(b: &[u8], at: usize) -> u32 {
    u32::from_le_bytes([b[at], b[at + 1], b[at + 2], b[at + 3]])
}

fn le16(b: &[u8], at: usize) -> usize {
    u16::from_le_bytes([b[at], b[at + 1]]) as usize
}

fn decompress(pt: &[u8], out: &mut [u8]) -> Result<usize, Fail> {
    let len = pt.len();
    if len < 16 {
        return Err(Fail::Data(format!("decrypted chunk is {len} bytes")));
    }
    if &pt[..4] == b"VSZa" {
        // "VSZa", crc32, zstd frame, then crc32, size, 4 bytes and "zsv"
        if len < 8 + 15 || &pt[len - 3..] != b"zsv" {
            return Err(Fail::Data("bad VZstd footer".into()));
        }
        let size = le32(pt, len - 11) as usize;
        if size != out.len() {
            return Err(Fail::Data(format!("VZstd size {size} != {}", out.len())));
        }
        let frame = &pt[8..len - 15];
        ZSTD.with(|z| {
            let mut z = z.borrow_mut();
            if z.is_none() {
                *z = Some(zstd::bulk::Decompressor::new().map_err(|e| Fail::Data(format!("zstd init: {e}")))?);
            }
            z.as_mut()
                .unwrap()
                .decompress_to_buffer(frame, out)
                .map_err(|e| Fail::Data(format!("zstd: {e}")))
        })
    } else if &pt[..3] == b"VZa" {
        // "VZa", 4 bytes, LZMA properties (1) + dictionary size (4), raw LZMA, then crc32, size, "zv"
        if len < 12 + 10 || &pt[len - 2..] != b"zv" {
            return Err(Fail::Data("bad VZip footer".into()));
        }
        let size = le32(pt, len - 6) as usize;
        if size != out.len() {
            return Err(Fail::Data(format!("VZip size {size} != {}", out.len())));
        }
        // Rebuilt as an .lzma ("alone") header: properties, dictionary size, uncompressed size
        let mut header = [0u8; 13];
        header[..5].copy_from_slice(&pt[7..12]);
        header[5..].copy_from_slice(&(size as u64).to_le_bytes());
        let data = &pt[12..len - 10];
        let mut stream = xz2::stream::Stream::new_lzma_decoder(u64::MAX)
            .map_err(|e| Fail::Data(format!("lzma init: {e}")))?;
        stream
            .process(&header, out, xz2::stream::Action::Run)
            .map_err(|e| Fail::Data(format!("lzma header: {e}")))?;
        let mut consumed = 0usize;
        loop {
            let produced = stream.total_out() as usize;
            if produced >= size {
                break;
            }
            let in_before = stream.total_in();
            let status = stream
                .process(&data[consumed..], &mut out[produced..], xz2::stream::Action::Run)
                .map_err(|e| Fail::Data(format!("lzma: {e}")))?;
            consumed += (stream.total_in() - in_before) as usize;
            let made = stream.total_out() as usize - produced;
            if status == xz2::stream::Status::StreamEnd || (made == 0 && stream.total_in() == in_before) {
                break;
            }
        }
        Ok(stream.total_out() as usize)
    } else if &pt[..4] == b"PK\x03\x04" {
        // One zip entry: local file header, then the data
        if len < 30 {
            return Err(Fail::Data("short PKZip header".into()));
        }
        let flags = le16(pt, 6);
        let method = le16(pt, 8);
        let csize = le32(pt, 18) as usize;
        let start = 30 + le16(pt, 26) + le16(pt, 28);
        if start > len {
            return Err(Fail::Data("bad PKZip header".into()));
        }
        let data = if csize == 0 || flags & 0x08 != 0 || start + csize > len {
            &pt[start..]
        } else {
            &pt[start..start + csize]
        };
        match method {
            0 => {
                if data.len() < out.len() {
                    return Err(Fail::Data("short stored PKZip entry".into()));
                }
                let n = out.len();
                out.copy_from_slice(&data[..n]);
                Ok(n)
            }
            8 => miniz_oxide::inflate::decompress_slice_iter_to_slice(out, std::iter::once(data), false, true)
                .map_err(|e| Fail::Data(format!("inflate: {e:?}"))),
            m => Err(Fail::Data(format!("PKZip method {m}"))),
        }
    } else {
        Err(Fail::Data(format!("unknown chunk compression {:02x?}", &pt[..4])))
    }
}

/// Adler-32 as Steam computes it for chunks: both sums start at 0, not 1.
fn adler32(data: &[u8]) -> u32 {
    const MOD: u32 = 65521;
    let (mut a, mut b) = (0u32, 0u32);
    for block in data.chunks(5552) {
        for &x in block {
            a += x as u32;
            b += a;
        }
        a %= MOD;
        b %= MOD;
    }
    (b << 16) | a
}

/// The downloaders that may still write. A fetch cannot be interrupted while it waits for the network, so it asks again just before
/// it writes, and holds the read lock for the write: once `end` has returned, nothing of that downloader touches a file any more.
static SESSIONS: RwLock<BTreeSet<i64>> = RwLock::new(BTreeSet::new());
static NEXT_SESSION: AtomicI64 = AtomicI64::new(1);

fn begin_session() -> i64 {
    let id = NEXT_SESSION.fetch_add(1, Ordering::Relaxed);
    SESSIONS.write().unwrap_or_else(|e| e.into_inner()).insert(id);
    id
}

fn end_session(id: i64) {
    SESSIONS.write().unwrap_or_else(|e| e.into_inner()).remove(&id);
}

fn write_chunk(session: i64, file: &str, data: &[u8], offset: u64) -> Result<(), Fail> {
    let open = SESSIONS.read().unwrap_or_else(|e| e.into_inner());
    if !open.contains(&session) {
        return Err(Fail::File(format!("the download was closed, {file}@{offset} is not written")));
    }
    let f = OpenOptions::new()
        .write(true)
        .open(file)
        .map_err(|e| Fail::File(format!("open {file}: {e}")))?;
    f.write_all_at(data, offset)
        .map_err(|e| Fail::File(format!("write {file}@{offset}: {e}")))
}

#[allow(clippy::too_many_arguments)]
fn fetch(
    session: i64,
    host: &str,
    port: u16,
    https: bool,
    path: &str,
    key: &[u8],
    compressed: usize,
    uncompressed: usize,
    checksum: u32,
    file: &str,
    offset: u64,
) -> Result<usize, Fail> {
    BODY.with(|b| {
        OUT.with(|o| {
            let body = &mut *b.borrow_mut();
            let out = &mut *o.borrow_mut();
            fetch_body(host, port, https, path, body)?;
            if compressed > 0 && body.len() != compressed {
                return Err(Fail::Net(format!("got {} bytes, expected {compressed}", body.len())));
            }
            let pt = decrypt(key, &mut body[..])?;
            out.resize(uncompressed, 0);
            let n = decompress(pt, &mut out[..])?;
            if n != uncompressed {
                return Err(Fail::Data(format!("decompressed {n} bytes, expected {uncompressed}")));
            }
            let sum = adler32(&out[..n]);
            if sum != checksum {
                return Err(Fail::Data(format!("checksum {sum:08x} != {checksum:08x}")));
            }
            write_chunk(session, file, &out[..n], offset)?;
            // A large chunk buffer is not kept around for good
            if body.capacity() > 8 << 20 {
                *body = Vec::new();
            }
            if out.capacity() > 8 << 20 {
                *out = Vec::new();
            }
            Ok(n)
        })
    })
}

fn set_error(msg: String) {
    LAST_ERROR.with(|e| *e.borrow_mut() = msg);
}

/// Returns the uncompressed length written, or a negative error code (see the ERR_ constants).
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_in_dragonbra_javasteam_depotdownloader_NativeChunk_fetch<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    session: jlong,
    host: JString<'l>,
    port: jint,
    https: jboolean,
    path: JString<'l>,
    depot_key: JByteArray<'l>,
    compressed_length: jint,
    uncompressed_length: jint,
    checksum: jint,
    file: JString<'l>,
    offset: jlong,
) -> jint {
    let args = (|| -> Result<(String, String, Vec<u8>, String), jni::errors::Error> {
        let host: String = env.get_string(&host)?.into();
        let path: String = env.get_string(&path)?.into();
        let key = env.convert_byte_array(&depot_key)?;
        let file: String = env.get_string(&file)?.into();
        Ok((host, path, key, file))
    })();
    let (host, path, key, file) = match args {
        Ok(a) => a,
        Err(e) => {
            set_error(format!("arguments: {e}"));
            return ERR_INTERNAL;
        }
    };
    if port <= 0 || port > 65535 || uncompressed_length <= 0 || compressed_length < 0 || offset < 0 {
        set_error("bad arguments".into());
        return ERR_INTERNAL;
    }
    let result = catch_unwind(AssertUnwindSafe(|| {
        fetch(
            session,
            &host,
            port as u16,
            https != JNI_FALSE,
            &path,
            &key,
            compressed_length as usize,
            uncompressed_length as usize,
            checksum as u32,
            &file,
            offset as u64,
        )
    }));
    match result {
        Ok(Ok(n)) => n as jint,
        Ok(Err(Fail::Http(status))) => {
            set_error(format!("HTTP {status}"));
            ERR_HTTP_BASE - status as jint
        }
        Ok(Err(Fail::Net(m))) => {
            set_error(m);
            ERR_NET
        }
        Ok(Err(Fail::Data(m))) => {
            set_error(m);
            ERR_DATA
        }
        Ok(Err(Fail::File(m))) => {
            set_error(m);
            ERR_FILE
        }
        Err(_) => {
            // State left by a panic is not trusted
            CONNS.with(|c| c.borrow_mut().clear());
            set_error("panic".into());
            ERR_INTERNAL
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_in_dragonbra_javasteam_depotdownloader_NativeChunk_begin<'l>(_env: JNIEnv<'l>, _class: JClass<'l>) -> jlong {
    begin_session()
}

#[no_mangle]
pub extern "system" fn Java_in_dragonbra_javasteam_depotdownloader_NativeChunk_end<'l>(_env: JNIEnv<'l>, _class: JClass<'l>, session: jlong) {
    end_session(session)
}

/// The message for this thread's last failed fetch.
#[no_mangle]
pub extern "system" fn Java_in_dragonbra_javasteam_depotdownloader_NativeChunk_lastError<'l>(
    env: JNIEnv<'l>,
    _class: JClass<'l>,
) -> jstring {
    let msg = LAST_ERROR.with(|e| e.borrow().clone());
    env.new_string(msg).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_closed_download_writes_nothing_more() {
        let path = std::env::temp_dir().join(format!("steamchunk-closed-{}", std::process::id()));
        std::fs::write(&path, [7u8; 8]).unwrap();
        let session = begin_session();
        assert!(write_chunk(session, path.to_str().unwrap(), &[1, 1], 0).is_ok());
        end_session(session);
        assert!(write_chunk(session, path.to_str().unwrap(), &[2, 2], 0).is_err());
        assert_eq!(std::fs::read(&path).unwrap(), [1, 1, 7, 7, 7, 7, 7, 7]);
        std::fs::remove_file(&path).ok();
    }

    #[test]
    fn adler_matches_javasteam_seed_zero() {
        // zlib's Adler-32 of "Wikipedia" is 0x11E60398 with seed 1; with both sums at 0
        // the low half drops by 1 and the high half by the length (9)
        assert_eq!(adler32(b"Wikipedia"), 0x11E60398 - 9 * 65536 - 1);
    }
}
