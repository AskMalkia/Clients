use std::io::ErrorKind;

use crate::FfiMatrixError;

#[uniffi::export]
pub async fn verify_existing_file() -> Result<(), FfiMatrixError> {
    let llm_path = crate::Utils::minicpm5_path();

    crate::Utils::log_to_logcat(format!("Check path: {}", llm_path.to_string()));

    let meta = async_fs::metadata(&llm_path).await.map_err(|error| {
        if error.kind() == ErrorKind::NotFound {
            FfiMatrixError::Action
        } else {
            FfiMatrixError::Io(error.to_string())
        }
    })?;

    if !meta.is_file() {
        return Err(FfiMatrixError::Action);
    }

    let expected_hash = blake3::Hash::from_hex(crate::MINICPM5_2B_BLAKE3_HASH)
        .map_err(|err| FfiMatrixError::Io(format!("Invalid expected BLAKE3 hex: {err}")))?;

    let hash_path = std::path::PathBuf::from(&llm_path);
    let actual_hash = blocking::unblock(move || {
        let mut hasher = blake3::Hasher::new();
        hasher.update_mmap_rayon(&hash_path)?;
        Ok::<blake3::Hash, std::io::Error>(hasher.finalize())
    })
    .await
    .map_err(|err| FfiMatrixError::Io(format!("BLAKE3 mmap hash error: {err}")))?;

    if actual_hash != expected_hash {
        let _ = async_fs::remove_file(&llm_path).await;
        return Err(FfiMatrixError::Action);
    }

    Ok(())
}
