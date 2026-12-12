use camino::Utf8Path;
use reqwest::Client;
use std::{sync::Arc, time::Duration};

use crate::{FfiMatrixError, PKG_VERSION, Utils, init_database};

#[uniffi::export]
pub fn ffi_get_server_uri(is_debug: bool) -> String {
    matrix_common::Utils::get_uri(is_debug).to_string()
}

#[uniffi::export]
pub async fn ffi_health_check(is_debug: bool) -> Result<(), FfiMatrixError> {
    let runtime = crate::Utils::tokio_runtime()?;
    let url = format!("{}/health", ffi_get_server_uri(is_debug));

    runtime
        .spawn(async move {
            let resp = Client::new()
                .get(&url)
                .timeout(Duration::from_secs(5))
                .send()
                .await?;

            let status = resp.status();
            if status.is_success() {
                Ok(())
            } else {
                let body = resp.text().await.unwrap_or_default();
                Err(FfiMatrixError::Http(format!(
                    "{} - {}",
                    status.as_u16(),
                    body
                )))
            }
        })
        .await
        .map_err(|error| FfiMatrixError::Init(error.to_string()))?
}

#[uniffi::export]
pub fn ffi_version() -> String {
    PKG_VERSION.to_string()
}

#[uniffi::export]
pub fn ffi_log_to_logcat(message: String) {
    Utils::log_to_logcat(message)
}

#[uniffi::export]
pub async fn ffi_init_app(path: String) -> Result<(), FfiMatrixError> {
    std::panic::set_hook(Box::new(|info| {
        crate::Utils::log_to_logcat(format!("RUST PANIC: {info}"));
    }));

    let path = Utf8Path::new(&path).to_path_buf();
    crate::Utils::log_to_logcat(&format!("APP DIR - {path}"));
    crate::APP_FILES_DIR.swap(Arc::new(path.clone()));

    let runtime_error = "Unable to initialize Tokio runtime";
    let runtime = tokio::runtime::Runtime::new().map_err(|_| {
        crate::Utils::log_to_logcat(runtime_error);
        FfiMatrixError::Init(runtime_error.to_string())
    })?;

    crate::TOKIO_RUNTIME.set(runtime).map_err(|_| {
        crate::Utils::log_to_logcat("Unable to set Tokio runtime into static");
        FfiMatrixError::Init(runtime_error.to_string())
    })?;

    if let Err(error) = crate::Utils::check_app_dir_initialized().await {
        crate::Utils::log_to_logcat("Init App Directory error {error:}");

        return Err(error);
    }

    let db_file = path.join("matrix-app.db");
    crate::Utils::log_to_logcat(&format!("SIWS DB PATH - {db_file}"));
    init_database(db_file.as_str()).await?;

    // crate::FfiExtensionManager::init()?;

    Ok(())
}
