use futures_util::StreamExt;
use std::path::Path;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use tokio::fs::{self, File};
use tokio::io::AsyncWriteExt;

use crate::FfiMatrixError;

/// Implemented on the Kotlin side over UniFFI.
#[uniffi::export(with_foreign)]
pub trait DownloadProgressListener: Send + Sync {
    fn on_progress(&self, downloaded_bytes: i64, total_bytes: Option<i64>);
    fn on_verifying(&self);
    fn on_complete(&self);
    fn on_error(&self, message: String);
}

#[derive(uniffi::Object)]
pub struct DownloadHandle {
    cancelled: Arc<AtomicBool>,
}

#[uniffi::export]
impl DownloadHandle {
    pub fn cancel(&self) {
        self.cancelled.store(true, Ordering::SeqCst);
    }
}

#[derive(uniffi::Object)]
pub struct RustHttpDownloader {
    client: reqwest::Client,
}

#[uniffi::export]
impl RustHttpDownloader {
    #[uniffi::constructor]
    pub fn new() -> Result<Self, FfiMatrixError> {
        let roots = webpki_root_certs::TLS_SERVER_ROOT_CERTS
            .iter()
            .filter_map(|c| reqwest::Certificate::from_der(c.as_ref()).ok());

        // Advertises HTTP/2 via TLS ALPN and falls back to HTTP/1.1 if unsupported.
        let client = reqwest::Client::builder()
            .tls_certs_only(roots)
            .connect_timeout(std::time::Duration::from_secs(10))
            .read_timeout(std::time::Duration::from_secs(30))
            .build()
            .map_err(|e| FfiMatrixError::Http(e.to_string()))?;

        Ok(Self { client })
    }

    pub fn create_handle(&self) -> Arc<DownloadHandle> {
        Arc::new(DownloadHandle {
            cancelled: Arc::new(AtomicBool::new(false)),
        })
    }

    pub fn download_file(
        &self,
        handle: Arc<DownloadHandle>,
        listener: Arc<dyn DownloadProgressListener>,
    ) {
        let client = self.client.clone();

        let runtime = match crate::Utils::tokio_runtime() {
            Ok(runtime) => runtime,
            Err(error) => {
                listener.on_error(error.ui_message());

                return;
            }
        };

        runtime.spawn(async move {
            crate::Utils::log_to_logcat("task started");

            let l = listener.clone();
            let h = handle.clone();
            let inner = tokio::spawn(async move { run_stream(&client, &h, l.as_ref()).await });

            match inner.await {
                Ok(Ok(())) => {
                    if !handle.cancelled.load(Ordering::SeqCst) {
                        listener.on_complete();
                    }
                }
                Ok(Err(err)) => {
                    if !handle.cancelled.load(Ordering::SeqCst) {
                        listener.on_error(err);
                    }
                }
                Err(join_err) => listener.on_error(format!("Task failed: {join_err}")),
            }
        });

        // runtime.spawn(async move {
        //     match run_stream(&client, &url, &output_path, &handle, listener.as_ref()).await {
        //         Ok(()) => {
        //             if !handle.cancelled.load(Ordering::SeqCst) {
        //                 listener.on_complete();
        //             }
        //         }
        //         Err(err) => {
        //             if !handle.cancelled.load(Ordering::SeqCst) {
        //                 listener.on_error(err);
        //             }
        //         }
        //     }
        // });
    }
}

async fn run_stream(
    client: &reqwest::Client,
    handle: &DownloadHandle,
    listener: &dyn DownloadProgressListener,
) -> Result<(), String> {
    fn error_chain(e: &dyn std::error::Error) -> String {
        let mut s = e.to_string();
        let mut cur = e.source();
        while let Some(c) = cur {
            s.push_str(&format!(" -> {c}"));
            cur = c.source();
        }
        s
    }

    if handle.cancelled.load(Ordering::SeqCst) {
        return Ok(());
    }

    crate::Utils::log_to_logcat(format!("URL: {}", crate::MINICPM5_URI));

    let response = client.get(crate::MINICPM5_URI).send().await.map_err(|e| {
        format!(
            "Request failed: {} (connect={}, timeout={})",
            error_chain(&e),
            e.is_connect(),
            e.is_timeout()
        )
    })?;

    let total_bytes: Option<i64> = response
        .content_length()
        .and_then(|len| i64::try_from(len).ok());
    let mut downloaded_bytes: i64 = 0;

    listener.on_progress(downloaded_bytes, total_bytes);

    let mut llm_path = crate::Utils::minicpm5_path();

    let mut file = File::create(&llm_path)
        .await
        .map_err(|e| format!("Failed to create output file: {e}"))?;

    let mut stream = response.bytes_stream();

    while let Some(chunk_res) = stream.next().await {
        if handle.cancelled.load(Ordering::SeqCst) {
            drop(stream);
            let _ = file.shutdown().await;
            let _ = fs::remove_file(llm_path).await;
            return Ok(());
        }

        let chunk = chunk_res.map_err(|e| format!("Stream read error: {e}"))?;
        file.write_all(&chunk)
            .await
            .map_err(|e| format!("File write error: {e}"))?;

        downloaded_bytes += chunk.len() as i64;
        listener.on_progress(downloaded_bytes, total_bytes);
    }

    file.flush()
        .await
        .map_err(|e| format!("File flush error: {e}"))?;

    drop(file);

    if handle.cancelled.load(Ordering::SeqCst) {
        let _ = fs::remove_file(&llm_path).await;
        return Ok(());
    }

    // Already being verified in dashboard
    // listener.on_verifying();

    // let expected_hash = blake3::Hash::from_hex(crate::MINICPM5_2B_BLAKE3_HASH)
    //     .map_err(|e| format!("Invalid expected BLAKE3 hex constant: {e}"))?;

    // let hash_path = llm_path.clone();
    // let actual_hash = tokio::task::spawn_blocking(move || {
    //     let mut hasher = blake3::Hasher::new();
    //     hasher.update_mmap_rayon(hash_path.as_std_path())?;
    //     Ok::<blake3::Hash, std::io::Error>(hasher.finalize())
    // })
    // .await
    // .map_err(|e| format!("Hash task join error: {e}"))?
    // .map_err(|e| format!("BLAKE3 mmap hash error: {e}"))?;

    // if actual_hash != expected_hash {
    //     let _ = fs::remove_file(&llm_path).await;
    //     return Err(format!(
    //         "BLAKE3 mismatch: expected {expected_hash}, got {actual_hash}"
    //     ));
    // }

    Ok(())
}
