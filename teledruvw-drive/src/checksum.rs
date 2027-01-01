use anyhow::{Context, Result};
use sha2::{Digest, Sha256};
use std::fs::File;
use std::io::{Read, Seek, SeekFrom};
use std::path::Path;

/// Bounded 64 KiB streaming buffer so large files never blow RAM on a 4 GB laptop.
pub const STREAM_BUF_SIZE: usize = 64 * 1024;

pub fn sha256_file(path: &Path) -> Result<(String, u64)> {
    let mut file = File::open(path)
        .with_context(|| format!("Failed to open {} for checksumming", path.display()))?;
    let mut hasher = Sha256::new();
    let mut buf = vec![0u8; STREAM_BUF_SIZE];
    let mut total: u64 = 0;

    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
        total += n as u64;
    }

    Ok((hex::encode(hasher.finalize()), total))
}

pub fn sha256_range(path: &Path, offset: u64, len: u64) -> Result<String> {
    let mut file = File::open(path)
        .with_context(|| format!("Failed to open {} for range checksum", path.display()))?;
    file.seek(SeekFrom::Start(offset))?;
    let mut hasher = Sha256::new();
    let mut buf = vec![0u8; STREAM_BUF_SIZE];
    let mut remaining = len;

    while remaining > 0 {
        let to_read = (remaining as usize).min(buf.len());
        let n = file.read(&mut buf[..to_read])?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
        remaining -= n as u64;
    }

    Ok(hex::encode(hasher.finalize()))
}

pub fn sha256_bytes(data: &[u8]) -> String {
    let mut hasher = Sha256::new();
    hasher.update(data);
    hex::encode(hasher.finalize())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    #[test]
    fn streaming_sha256_matches_known_digest() {
        let dir = std::env::temp_dir().join(format!("td_chk_{}", std::process::id()));
        let _ = std::fs::create_dir_all(&dir);
        let file_path = dir.join("sample.bin");
        {
            let mut f = File::create(&file_path).unwrap();
            f.write_all(b"teledruvw-ssd-drive").unwrap();
        }
        let (digest, size) = sha256_file(&file_path).unwrap();
        assert_eq!(size, 19);
        assert_eq!(digest, sha256_bytes(b"teledruvw-ssd-drive"));
        let _ = std::fs::remove_dir_all(&dir);
    }
}
