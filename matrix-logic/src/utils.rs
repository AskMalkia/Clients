use arc_swap::ArcSwap;
use async_fs::create_dir_all;
use camino::{Utf8Path, Utf8PathBuf};
use std::sync::{LazyLock, OnceLock};

use crate::{FfiMatrixError, FfiMatrixResult};

pub(crate) static TOKIO_RUNTIME: OnceLock<tokio::runtime::Runtime> = OnceLock::new();

pub(crate) static APP_FILES_DIR: LazyLock<ArcSwap<Utf8PathBuf>> =
    LazyLock::new(|| ArcSwap::new(std::sync::Arc::new(Utf8Path::new("./").to_path_buf())));

pub const PKG_VERSION: &str = env!("CARGO_PKG_VERSION");

pub(crate) const APP_DIR: &str = ".MatrixUnits";
pub(crate) const MALKIA_EXTENSIONS_DIR: &str = ".MalkiaPlugins";
// pub(crate) static EXTENSIONS_MANAGER: OnceLock<FfiExtensionManager> = OnceLock::new();
pub(crate) const MINICPM_FILE_NAME: &str = "MiniCPM5-2B-Q4_K_M.gguf";

pub const MINICPM5_URI: &str = "https://huggingface.co/openbmb/MiniCPM5-2B-GGUF/resolve/8ad02b786ab81e33d465e1c80562640c55ab2877/MiniCPM5-2B-Q4_K_M.gguf?download=true";
// pub const MINICPM5_URI: &str = "http://172.17.0.1:3333/MiniCPM5-2B-Q4_K_M.gguf";
pub const MINICPM5_2B_BLAKE3_HASH: &str =
    "b51e151caefdd9ecdb42939f1a31ce5fa40092aed29740b138941914075704b0";
// pub(crate) fn app_storage() -> Result<&'static AppStorage, RustFfiError> {
//     APP_DB.get().ok_or(RustFfiError::AppStorageNotInitialized)
// }

pub(crate) struct Utils;

impl Utils {
    pub fn tokio_runtime() -> Result<&'static tokio::runtime::Runtime, FfiMatrixError> {
        crate::TOKIO_RUNTIME
            .get()
            .ok_or_else(|| FfiMatrixError::Init("Tokio Runtime Not Set".to_string()))
    }

    pub fn log_to_logcat(message: impl AsRef<str>) {
        unsafe {
            android_log_sys::__android_log_print(
                android_log_sys::LogPriority::DEBUG as i32,
                std::ffi::CString::new("MatrixUnits::native> ")
                    .unwrap_or_default()
                    .as_ptr(),
                std::ffi::CString::new(message.as_ref())
                    .unwrap_or_default()
                    .as_ptr(),
            );
        }
    }

    pub async fn check_app_dir_initialized() -> FfiMatrixResult<()> {
        Ok(create_dir_all(&*Self::files_dir()).await?)
    }

    fn get_add_dir() -> std::sync::Arc<Utf8PathBuf> {
        crate::APP_FILES_DIR.load().clone()
    }

    pub fn files_dir() -> Utf8PathBuf {
        let mut path: Utf8PathBuf = (*Self::get_add_dir()).clone();
        path.push(APP_DIR);

        path
    }

    pub fn extesions_dir() -> Utf8PathBuf {
        let mut path: Utf8PathBuf = (*Self::get_add_dir()).clone();
        path.push(MALKIA_EXTENSIONS_DIR);

        path
    }

    pub fn minicpm5_path() -> Utf8PathBuf {
        let mut path: Utf8PathBuf = Self::files_dir();
        path.push(MINICPM_FILE_NAME);

        path
    }

    // pub fn extensions_manager() -> Result<&'static FfiExtensionManager, FfiMatrixError> {
    //     EXTENSIONS_MANAGER
    //         .get()
    //         .ok_or_else(|| FfiMatrixError::Extension("error".to_string()))
    // }

    pub fn to_base58(data: &[u8]) -> String {
        bs58::encode(&data).into_string()
    }
}
