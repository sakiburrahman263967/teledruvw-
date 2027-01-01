use crate::checksum::{sha256_file, STREAM_BUF_SIZE};
use anyhow::{bail, Context, Result};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::fs::{self, File};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChunkEntry {
    pub index: u32,
    pub offset: u64,
    pub size: u64,
    pub sha256: String,
    pub file_name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ChunkManifest {
    pub file_name: String,
    pub total_size: u64,
    pub whole_sha256: String,
    pub chunk_size: u64,
    pub chunks: Vec<ChunkEntry>,
}

/// Split a large file into bounded chunks inside `out_dir`, resuming safely by skipping
/// already-written chunks whose SHA-256 matches the expected byte range.
pub fn split_file_into_chunks(
    source: &Path,
    out_dir: &Path,
    chunk_size: u64,
) -> Result<ChunkManifest> {
    if chunk_size == 0 {
        bail!("chunk_size must be > 0");
    }
    fs::create_dir_all(out_dir)?;

    let file_name = source
        .file_name()
        .map(|s| s.to_string_lossy().to_string())
        .unwrap_or_else(|| "file.bin".to_string());

    let (whole_sha256, total_size) = sha256_file(source)?;
    let mut src = File::open(source)
        .with_context(|| format!("Failed to open source file {}", source.display()))?;

    let mut chunks = Vec::new();
    let mut offset: u64 = 0;
    let mut index: u32 = 0;
    let mut buf = vec![0u8; STREAM_BUF_SIZE];

    while offset < total_size || (total_size == 0 && index == 0) {
        let target_len = if total_size == 0 {
            0
        } else {
            chunk_size.min(total_size - offset)
        };
        let chunk_name = format!("{}.part{:04}.tdchunk", file_name, index);
        let chunk_path = out_dir.join(&chunk_name);

        // Resume support: compute expected checksum if chunk already exists on disk.
        let mut reuse_existing = false;
        if chunk_path.exists() {
            if let Ok((existing_hash, existing_size)) = sha256_file(&chunk_path) {
                if existing_size == target_len {
                    let expected = crate::checksum::sha256_range(source, offset, target_len)?;
                    if existing_hash == expected {
                        chunks.push(ChunkEntry {
                            index,
                            offset,
                            size: target_len,
                            sha256: existing_hash,
                            file_name: chunk_name.clone(),
                        });
                        reuse_existing = true;
                    }
                }
            }
        }

        if !reuse_existing {
            src.seek(SeekFrom::Start(offset))?;
            let tmp_path = out_dir.join(format!("{}.tmp", chunk_name));
            let mut dst = File::create(&tmp_path)?;
            let mut hasher = Sha256::new();
            let mut remaining = target_len;

            while remaining > 0 {
                let to_read = (remaining as usize).min(buf.len());
                let n = src.read(&mut buf[..to_read])?;
                if n == 0 {
                    bail!("Unexpected EOF while chunking {} at offset {}", source.display(), offset);
                }
                dst.write_all(&buf[..n])?;
                hasher.update(&buf[..n]);
                remaining -= n as u64;
            }
            dst.flush()?;
            fs::rename(&tmp_path, &chunk_path)?;

            chunks.push(ChunkEntry {
                index,
                offset,
                size: target_len,
                sha256: hex::encode(hasher.finalize()),
                file_name: chunk_name,
            });
        }

        offset += target_len;
        index += 1;
        if total_size == 0 {
            break;
        }
    }

    let manifest = ChunkManifest {
        file_name,
        total_size,
        whole_sha256,
        chunk_size,
        chunks,
    };

    let manifest_path = out_dir.join(format!("{}.manifest.json", manifest.file_name));
    fs::write(&manifest_path, serde_json::to_string_pretty(&manifest)?)?;

    Ok(manifest)
}

/// Reassemble chunks back into `destination` using bounded streaming buffers and verify
/// BOTH every individual chunk SHA-256 and the final whole-file SHA-256.
pub fn join_chunks_verified(
    manifest: &ChunkManifest,
    chunks_dir: &Path,
    destination: &Path,
) -> Result<()> {
    if let Some(parent) = destination.parent() {
        fs::create_dir_all(parent)?;
    }
    let tmp_dest = PathBuf::from(format!("{}.reassembling", destination.display()));
    let mut dst = File::create(&tmp_dest)?;
    let mut whole_hasher = Sha256::new();
    let mut buf = vec![0u8; STREAM_BUF_SIZE];
    let mut total_written: u64 = 0;

    for chunk in &manifest.chunks {
        let chunk_path = chunks_dir.join(&chunk.file_name);
        if !chunk_path.exists() {
            let _ = fs::remove_file(&tmp_dest);
            bail!("Missing chunk {} ({})", chunk.index, chunk_path.display());
        }

        let mut f = File::open(&chunk_path)?;
        let mut chunk_hasher = Sha256::new();
        let mut chunk_bytes: u64 = 0;

        loop {
            let n = f.read(&mut buf)?;
            if n == 0 {
                break;
            }
            dst.write_all(&buf[..n])?;
            chunk_hasher.update(&buf[..n]);
            whole_hasher.update(&buf[..n]);
            chunk_bytes += n as u64;
            total_written += n as u64;
        }

        let got_chunk_hash = hex::encode(chunk_hasher.finalize());
        if chunk_bytes != chunk.size || got_chunk_hash != chunk.sha256 {
            let _ = fs::remove_file(&tmp_dest);
            bail!(
                "Integrity error in chunk {}: expected {} ({} B), got {} ({} B)",
                chunk.index,
                chunk.sha256,
                chunk.size,
                got_chunk_hash,
                chunk_bytes
            );
        }
    }

    dst.flush()?;
    let got_whole = hex::encode(whole_hasher.finalize());
    if total_written != manifest.total_size || got_whole != manifest.whole_sha256 {
        let _ = fs::remove_file(&tmp_dest);
        bail!(
            "Whole-file integrity mismatch: expected {} ({} B), got {} ({} B)",
            manifest.whole_sha256,
            manifest.total_size,
            got_whole,
            total_written
        );
    }

    fs::rename(&tmp_dest, destination)?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn split_resume_and_join_matches_checksum() {
        let base = std::env::temp_dir().join(format!("td_chunk_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(&base).unwrap();

        let src = base.join("big.bin");
        let data: Vec<u8> = (0..(150 * 1024 + 17)).map(|i| (i % 251) as u8).collect();
        fs::write(&src, &data).unwrap();

        let chunks_dir = base.join("chunks");
        let manifest = split_file_into_chunks(&src, &chunks_dir, 40 * 1024).unwrap();
        assert_eq!(manifest.chunks.len(), 4);

        // Resume run reuses intact chunks cleanly
        let manifest2 = split_file_into_chunks(&src, &chunks_dir, 40 * 1024).unwrap();
        assert_eq!(manifest, manifest2);

        let restored = base.join("restored.bin");
        join_chunks_verified(&manifest, &chunks_dir, &restored).unwrap();
        let restored_bytes = fs::read(&restored).unwrap();
        assert_eq!(data, restored_bytes);

        // Tamper detection must fail loudly
        let bad_chunk = chunks_dir.join(&manifest.chunks[1].file_name);
        let mut raw = fs::read(&bad_chunk).unwrap();
        raw[0] ^= 0xFF;
        fs::write(&bad_chunk, raw).unwrap();
        let bad_out = base.join("bad.bin");
        assert!(join_chunks_verified(&manifest, &chunks_dir, &bad_out).is_err());

        let _ = fs::remove_dir_all(&base);
    }
}
