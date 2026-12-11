use async_dup::Arc;
use async_lock::Mutex;
use core::fmt;
use matrix_runtime::ExtensionManager;

use crate::{FfiMatrixResult, Harness};

pub(crate) struct FfiExtensionManager(pub(crate) Arc<Mutex<ExtensionManager>>);

impl FfiExtensionManager {
    pub fn init() -> FfiMatrixResult<()> {
        let new_self = Self::new()?;

        if crate::EXTENSIONS_MANAGER.set(new_self).is_err() {};

        Ok(())
    }

    pub fn new() -> wasmtime::Result<Self> {
        let manager = ExtensionManager::new()?;

        Ok(Self(Arc::new(Mutex::new(manager))))
    }

    pub async fn list_extensions(&self) -> Vec<String> {
        self.0.lock().await.list_extensions()
    }

    pub async fn get_extension_description(
        &self,
        extension_name: &str,
    ) -> FfiMatrixResult<Option<String>> {
        Ok(Some(
            self.0
                .lock()
                .await
                .call_extension_description(extension_name)?,
        ))
    }

    pub async fn load_extensions(&self) -> wasmtime::Result<()> {
        let extensions_dir = crate::Utils::extesions_dir();

        crate::Utils::log_to_logcat(format!("LOAD EXT PATH {}", extensions_dir.to_string()));

        ExtensionManager::load_extensions(self.0.clone(), extensions_dir.to_path_buf()).await?;

        Ok(())
    }
}

impl fmt::Debug for Harness {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "Extension")
    }
}
