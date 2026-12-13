use crate::{FfiMatrixError, StoredToken, get_valid_siws_token};

#[uniffi::export]
pub async fn ffi_get_valid_siws_token(
    address: Option<String>,
) -> Result<Option<StoredToken>, FfiMatrixError> {
    get_valid_siws_token(address.as_deref()).await
}
