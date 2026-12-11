use crate::FfiMatrixError;

#[uniffi::export]
pub async fn list_extensions() -> Result<Vec<String>, FfiMatrixError> {
    Ok(crate::Utils::extensions_manager()?.list_extensions().await)
}

#[uniffi::export]
pub async fn load_extensions() -> Result<(), FfiMatrixError> {
    Ok(crate::Utils::extensions_manager()?
        .load_extensions()
        .await?)
}

#[uniffi::export]
pub async fn get_extension_description(
    plugin_name: String,
) -> Result<Option<String>, FfiMatrixError> {
    Ok(crate::Utils::extensions_manager()?
        .get_extension_description(&plugin_name)
        .await?)
}

#[uniffi::export]
pub async fn download_plugin(url: String) -> Result<String, FfiMatrixError> {
    let saved_path = crate::download_plugin_to_dir(url)
        .await
        .map_err(|error| FfiMatrixError::Extension(error))?;

    Ok(saved_path.to_string_lossy().into_owned())
}
