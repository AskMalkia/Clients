use reqwest::Client;
use serde::Serialize;
use std::sync::Arc;

use crate::FfiMatrixResult;

#[derive(Serialize)]
struct RegisterTokenPayload<'a> {
    device_id: &'a str,
    token: &'a str,
    platform: &'a str,
}

#[derive(Serialize)]
struct DeleteTokenPayload<'a> {
    token: &'a str,
}

#[derive(uniffi::Object)]
pub struct FfiFcmApiClient {
    base_url: String,
    http: Arc<Client>,
}

#[uniffi::export]
impl FfiFcmApiClient {
    #[uniffi::constructor]
    pub fn new(base_url: String) -> FfiMatrixResult<Arc<Self>> {
        let trimmed = base_url.trim_end_matches('/').to_string();
        let http = Arc::new(Client::new());
        Ok(Arc::new(Self {
            base_url: trimmed,
            http,
        }))
    }

    pub async fn register_token(
        &self,
        device_id: String,
        token: String,
        platform: Option<String>,
    ) -> FfiMatrixResult<()> {
        let runtime = crate::Utils::tokio_runtime()?;

        let http = self.http.clone();
        let base_url = self.base_url.clone();

        crate::Utils::log_to_logcat(&format!("register_token POST {base_url}"));

        runtime
            .spawn(async move {
                let platform_str = platform.unwrap_or_else(|| "android".to_string());
                let url = format!("{}/tokens", base_url);
                let payload = RegisterTokenPayload {
                    device_id: &device_id,
                    token: &token,
                    platform: &platform_str,
                };

                let resp = http.post(&url).json(&payload).send().await?;
                let status = resp.status();
                if status.is_success() {
                    Ok(())
                } else {
                    let body = resp.text().await.unwrap_or_default();
                    Err(crate::FfiMatrixError::Http(format!(
                        "{} - {}",
                        status.as_u16(),
                        body
                    )))
                }
            })
            .await
            .map_err(|error| crate::FfiMatrixError::Init(error.to_string()))?
    }

    pub async fn delete_token(&self, token: String) -> FfiMatrixResult<()> {
        let runtime = crate::Utils::tokio_runtime()?;
        let http = self.http.clone();
        let url = format!("{}/tokens", self.base_url);

        runtime
            .spawn(async move {
                let payload = DeleteTokenPayload { token: &token };
                let resp = http.delete(&url).json(&payload).send().await?;
                let status = resp.status();
                if status.is_success() {
                    Ok(())
                } else {
                    let body = resp.text().await.unwrap_or_default();
                    Err(crate::FfiMatrixError::Http(format!(
                        "{} - {}",
                        status.as_u16(),
                        body
                    )))
                }
            })
            .await
            .map_err(|error| crate::FfiMatrixError::Init(error.to_string()))?
    }
}
