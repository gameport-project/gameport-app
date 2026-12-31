//! The byte-by-byte reading of a game's files for its problem report. Kotlin reads (and inflates) the files and keeps the lists of words
//! and the rules; only the two loops over every byte are here.

use jni::objects::{JByteArray, JClass, JIntArray};
use jni::sys::{jboolean, jbyteArray, jint};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

/// The longest run of printable characters looked at in one piece, and the shortest worth anything: as in XrStrings.kt.
const MAX_RUN: usize = 4096;
const MIN_RUN: usize = 6;
const NEEDLES: [&[u8]; 4] = [b"/interaction_profiles/", b"/user/", b"_Left_", b"_Right_"];

/// Looks for `words` (at most 32, at least 2 bytes each) in `bytes`. Returns `met` with one bit more for each word found. A word
/// already in `met` is not looked for again, except those of `every`, whose every position is added to `hits`.
fn find_words(
    bytes: &[u8],
    words: &[&[u8]],
    mut met: u32,
    every: u32,
    hits: &mut Vec<usize>,
) -> u32 {
    let mut starts = vec![0u32; 1 << 16];
    for (index, word) in words.iter().enumerate() {
        starts[pair(word[0], word[1])] |= 1 << index;
    }
    for (at, two) in bytes.windows(2).enumerate() {
        let mut candidates = starts[pair(two[0], two[1])] & (!met | every);
        while candidates != 0 {
            let index = candidates.trailing_zeros();
            candidates &= candidates - 1;
            if !bytes[at..].starts_with(words[index as usize]) {
                continue;
            }
            met |= 1 << index;
            if every & (1 << index) != 0 {
                hits.push(at);
            }
        }
    }
    met
}

fn pair(first: u8, second: u8) -> usize {
    (first as usize) << 8 | second as usize
}

/// The runs of printable characters that may name a controller, one a line, and how many bytes were dealt with. Unless `last`, the
/// run the bytes end on is left for the next call, which starts with it.
fn runs(bytes: &[u8], last: bool) -> (usize, Vec<u8>) {
    let mut out = Vec::new();
    let mut start = 0;
    let mut length = 0;
    for (at, byte) in bytes.iter().enumerate() {
        if (0x20..=0x7e).contains(byte) {
            if length == 0 {
                start = at;
            }
            length += 1;
            if length == MAX_RUN {
                keep(&bytes[start..start + length], &mut out);
                length = 0;
            }
        } else if length != 0 {
            keep(&bytes[start..start + length], &mut out);
            length = 0;
        }
    }
    if length != 0 {
        if !last {
            return (start, out);
        }
        keep(&bytes[start..], &mut out);
    }
    (bytes.len(), out)
}

fn keep(run: &[u8], out: &mut Vec<u8>) {
    if run.len() >= MIN_RUN
        && NEEDLES
            .iter()
            .any(|needle| run.windows(needle.len()).any(|part| part == *needle))
    {
        out.extend_from_slice(run);
        out.push(b'\n');
    }
}

fn first_bytes(env: &JNIEnv, array: &JByteArray, length: jint) -> jni::errors::Result<Vec<u8>> {
    let mut bytes = vec![0i8; length.max(0) as usize];
    env.get_byte_array_region(array, 0, &mut bytes)?;
    Ok(bytes.into_iter().map(|b| b as u8).collect())
}

/// `words` is the words, each ended by a line break. `hits[0]` gets the number of positions, the positions follow (as many as fit).
/// Returns the new `met`, or -1 when something went wrong (bit 31 is never a word: there are at most 31).
#[no_mangle]
pub extern "system" fn Java_app_gameport_core_sync_NativeScan_findWords<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    buffer: JByteArray<'local>,
    length: jint,
    words: JByteArray<'local>,
    met: jint,
    every: jint,
    hits: JIntArray<'local>,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<jint> {
        let bytes = first_bytes(&env, &buffer, length)?;
        let joined = env.convert_byte_array(&words)?;
        let words: Vec<&[u8]> = joined
            .split(|b| *b == b'\n')
            .filter(|w| w.len() >= 2)
            .collect();
        if words.len() > 31 {
            return Ok(-1);
        }
        let mut found = Vec::new();
        let met = find_words(&bytes, &words, met as u32, every as u32, &mut found);
        let room = (env.get_array_length(&hits)? as usize).saturating_sub(1);
        let mut answer = vec![found.len().min(room) as jint];
        answer.extend(found.iter().take(room).map(|&at| at as jint));
        env.set_int_array_region(&hits, 0, &answer)?;
        Ok(met as jint)
    }))
    .ok()
    .and_then(Result::ok)
    .unwrap_or_else(|| {
        let _ = env.exception_clear();
        -1
    })
}

/// Four bytes (little endian) telling how many bytes of `buffer` were dealt with, then the runs kept. Null when something went wrong.
#[no_mangle]
pub extern "system" fn Java_app_gameport_core_sync_NativeScan_textRuns<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    buffer: JByteArray<'local>,
    length: jint,
    last: jboolean,
) -> jbyteArray {
    catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<jbyteArray> {
        let bytes = first_bytes(&env, &buffer, length)?;
        let (used, text) = runs(&bytes, last != 0);
        let mut answer = (used as u32).to_le_bytes().to_vec();
        answer.extend_from_slice(&text);
        Ok(env.byte_array_from_slice(&answer)?.into_raw())
    }))
    .ok()
    .and_then(Result::ok)
    .unwrap_or_else(|| {
        let _ = env.exception_clear();
        std::ptr::null_mut()
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn found(bytes: &[u8], words: &[&[u8]], every: u32) -> (u32, Vec<usize>) {
        let mut hits = Vec::new();
        let met = find_words(bytes, words, 0, every, &mut hits);
        (met, hits)
    }

    #[test]
    fn words_are_found_anywhere_even_inside_one_another() {
        let words: [&[u8]; 3] = [b"SteamAPI_Init", b"API", b"Lepton"];
        assert_eq!(found(b"xxSteamAPI_Init", &words, 0).0, 0b011);
        assert_eq!(found(b"Lepto", &words, 0).0, 0);
        assert_eq!(found(b"", &words, 0).0, 0);
    }

    #[test]
    fn a_word_asked_every_time_gives_each_position() {
        let words: [&[u8]; 1] = [b"ab"];
        assert_eq!(found(b"abxabab", &words, 1).1, vec![0, 3, 5]);
        assert!(found(b"abxab", &words, 0).1.is_empty());
    }

    #[test]
    fn the_run_the_bytes_end_on_waits_for_the_rest() {
        let bytes = b"\0/user/hand/left\0/user/ha";
        assert_eq!(runs(bytes, false), (17, b"/user/hand/left\n".to_vec()));
        assert_eq!(
            runs(bytes, true),
            (bytes.len(), b"/user/hand/left\n/user/ha\n".to_vec())
        );
    }

    #[test]
    fn a_very_long_run_is_cut_at_the_longest() {
        let mut bytes = vec![b'a'; MAX_RUN + 10];
        bytes[..7].copy_from_slice(b"_Left_x");
        let (used, text) = runs(&bytes, true);
        assert_eq!((used, text.len()), (bytes.len(), MAX_RUN + 1));
    }
}
