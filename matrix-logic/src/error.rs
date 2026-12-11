pub type FfiMatrixResult<T, E = FfiMatrixError> = Result<T, E>;

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum FfiMatrixError {
    #[error("Init: {0}")]
    Init(String),
    #[error("{0}")]
    Io(String),
    #[error("{0}")]
    Http(String),
    #[error("Perform the next action when this is encountered instead of showing an error")]
    Action,
    #[error("Extension error: {0}")]
    Extension(String),
}

#[uniffi::export]
impl FfiMatrixError {
    pub fn ui_message(&self) -> String {
        let message = self.to_string();

        crate::Utils::log_to_logcat(format!("Error log: {message}"));

        message
    }
}

impl From<reqwest::Error> for FfiMatrixError {
    fn from(err: reqwest::Error) -> Self {
        Self::Http(err.to_string())
    }
}

impl From<std::io::Error> for FfiMatrixError {
    fn from(error: std::io::Error) -> Self {
        tracing::error!("{error:?}");

        Self::Io(error.to_string())
    }
}

// impl From<wasmtime::Error> for FfiMatrixError {
//     fn from(error: wasmtime::Error) -> Self {
//         tracing::error!("{error:?}");

//         Self::Extension(error.to_string())
//     }
// }
