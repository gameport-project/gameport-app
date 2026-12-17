//! The content digest of an APK signature (schemes v2 and v3, SHA-256), computed natively.
//!
//! This is the only expensive part of signing a patched game, and the only part done here: the key, the signing block and every decision
//! stay in Kotlin (`RustApkSigner`). The file is read with `pread` and not mapped, so that a read error is an error returned to the
//! caller, where a mapped file would kill the app with a SIGBUS.
use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jbyteArray, jint, jlong};
use jni::JNIEnv;
use sha2::{Digest, Sha256};
use std::fs::File;
use std::io;
use std::os::unix::fs::FileExt;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::thread;

const CHUNK: u64 = 1 << 20;
const MAX_THREADS: usize = 6;

fn hash_chunk(data: &[u8]) -> [u8; 32] {
    let mut hash = Sha256::new();
    hash.update([0xa5]);
    hash.update((data.len() as u32).to_le_bytes());
    hash.update(data);
    hash.finalize().into()
}

/// The entries are the first `entries` bytes of `file` followed by `padding` zeros. The directory and the end record are given as bytes.
fn content_digest(file: &File, entries: u64, padding: u64, directory: &[u8], end: &[u8]) -> io::Result<[u8; 32]> {
    let padded = entries + padding;
    let count = padded.div_ceil(CHUNK) as usize;
    let next = AtomicUsize::new(0);
    let failed = AtomicBool::new(false);
    let threads = thread::available_parallelism().map_or(1, |n| n.get()).clamp(1, MAX_THREADS);

    let worker = || -> io::Result<Vec<(usize, [u8; 32])>> {
        let mut buffer = vec![0u8; CHUNK as usize];
        let mut done = Vec::new();
        while !failed.load(Ordering::Relaxed) {
            let index = next.fetch_add(1, Ordering::Relaxed);
            if index >= count {
                break;
            }
            let start = index as u64 * CHUNK;
            let length = (padded - start).min(CHUNK) as usize;
            let from_file = entries.saturating_sub(start).min(length as u64) as usize;
            if let Err(error) = file.read_exact_at(&mut buffer[..from_file], start) {
                failed.store(true, Ordering::Relaxed);
                return Err(error);
            }
            buffer[from_file..length].fill(0);
            done.push((index, hash_chunk(&buffer[..length])));
        }
        Ok(done)
    };

    let mut digests = vec![[0u8; 32]; count];
    thread::scope(|scope| -> io::Result<()> {
        let mut handles = Vec::new();
        for _ in 0..threads {
            handles.push(thread::Builder::new().spawn_scoped(scope, worker)?);
        }
        for handle in handles {
            let done = handle.join().map_err(|_| io::Error::other("a digest worker panicked"))??;
            for (index, digest) in done {
                digests[index] = digest;
            }
        }
        Ok(())
    })?;
    for section in [directory, end] {
        digests.extend(section.chunks(CHUNK as usize).map(hash_chunk));
    }

    let mut top = Sha256::new();
    top.update([0x5a]);
    top.update((digests.len() as u32).to_le_bytes());
    for digest in &digests {
        top.update(digest);
    }
    Ok(top.finalize().into())
}

#[no_mangle]
pub extern "system" fn Java_app_gameport_core_patch_signing_NativeContentDigest_compute<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
    entries: jlong,
    padding: jint,
    directory: JByteArray<'local>,
    end: JByteArray<'local>,
) -> jbyteArray {
    let result = catch_unwind(AssertUnwindSafe(|| -> Result<jbyteArray, String> {
        if entries < 0 || padding < 0 {
            return Err("negative length".into());
        }
        let path: String = env.get_string(&path).map_err(|e| e.to_string())?.into();
        let directory = env.convert_byte_array(&directory).map_err(|e| e.to_string())?;
        let end = env.convert_byte_array(&end).map_err(|e| e.to_string())?;
        let file = File::open(path).map_err(|e| e.to_string())?;
        let digest = content_digest(&file, entries as u64, padding as u64, &directory, &end).map_err(|e| e.to_string())?;
        Ok(env.byte_array_from_slice(&digest).map_err(|e| e.to_string())?.into_raw())
    }));
    let message = match result {
        Ok(Ok(array)) => return array,
        Ok(Err(message)) => message,
        Err(_) => "panic in the native digest".to_string(),
    };
    if !env.exception_check().unwrap_or(true) {
        let _ = env.throw_new("java/io/IOException", message);
    }
    std::ptr::null_mut()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    fn reference(parts: &[&[u8]]) -> [u8; 32] {
        let digests: Vec<_> = parts.iter().flat_map(|p| p.chunks(CHUNK as usize).map(hash_chunk)).collect();
        let mut top = Sha256::new();
        top.update([0x5a]);
        top.update((digests.len() as u32).to_le_bytes());
        for d in &digests {
            top.update(d);
        }
        top.finalize().into()
    }

    fn check(name: &str, entries: usize, padding: usize) {
        let data: Vec<u8> = (0..entries).map(|i| (i * 31 % 251) as u8).collect();
        let path = std::env::temp_dir().join(format!("apkdigest-{}-{name}", std::process::id()));
        // More bytes than the entries, as in a real file: the directory follows them and must not be read as padding.
        let mut file = File::create(&path).unwrap();
        file.write_all(&data).unwrap();
        file.write_all(&[9; 5000]).unwrap();
        let mut padded = data.clone();
        padded.resize(entries + padding, 0);
        let got = content_digest(&File::open(&path).unwrap(), entries as u64, padding as u64, b"directory", b"end");
        std::fs::remove_file(&path).ok();
        assert_eq!(got.unwrap(), reference(&[&padded, b"directory", b"end"]));
    }

    #[test] fn smaller_than_a_chunk() { check("small", 1000, 3096) }
    #[test] fn exactly_one_chunk() { check("one", 1 << 20, 0) }
    #[test] fn padding_opens_a_new_chunk() { check("edge", (1 << 20) - 10, 4096) }
    #[test] fn many_chunks() { check("many", 17 * (1 << 20) + 123, 3973) }
    #[test] fn a_file_shorter_than_announced_is_an_error() {
        let path = std::env::temp_dir().join(format!("apkdigest-{}-short", std::process::id()));
        std::fs::write(&path, [1; 10]).unwrap();
        let got = content_digest(&File::open(&path).unwrap(), 5000, 0, b"", b"");
        std::fs::remove_file(&path).ok();
        assert!(got.is_err());
    }
}
