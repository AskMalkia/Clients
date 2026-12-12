use matrix_common::siws::{
    ApiErrorBody, CHALLENGE_PATH, ChallengeRequest, ChallengeResponse, VERIFY_PATH, VerifyRequest,
    VerifyResponse,
};
use reqwest::Client;
use serde::{Serialize, de::DeserializeOwned};
use std::{sync::Arc, time::Duration};

use crate::{FfiMatrixError, FfiMatrixResult};

const REQUEST_TIMEOUT: Duration = Duration::from_secs(15);

fn error_message(body: &str) -> String {
    serde_json::from_str::<ApiErrorBody>(body)
        .map(|e| e.error)
        .unwrap_or_else(|_| body.to_string())
}

#[derive(uniffi::Object)]
pub struct FfiSiwsClient {
    base_url: String,
    http: Arc<Client>,
}

#[uniffi::export]
impl FfiSiwsClient {
    #[uniffi::constructor]
    pub fn new(base_url: String) -> FfiMatrixResult<Arc<Self>> {
        let http = Client::builder().timeout(REQUEST_TIMEOUT).build()?;

        Ok(Arc::new(Self {
            base_url: base_url.trim_end_matches('/').to_string(),
            http: Arc::new(http),
        }))
    }

    pub async fn request_challenge(&self, address: String) -> FfiMatrixResult<ChallengeResponse> {
        self.post_json(CHALLENGE_PATH, ChallengeRequest { address })
            .await
    }

    pub async fn verify(
        &self,
        address: String,
        nonce: String,
        signature: String,
    ) -> FfiMatrixResult<VerifyResponse> {
        self.post_json(
            VERIFY_PATH,
            VerifyRequest {
                address,
                nonce,
                signature,
            },
        )
        .await
    }
}

impl FfiSiwsClient {
    async fn post_json<B, T>(&self, path: &str, body: B) -> FfiMatrixResult<T>
    where
        B: Serialize + Send + 'static,
        T: DeserializeOwned + Send + 'static,
    {
        let runtime = crate::Utils::tokio_runtime()?;
        let http = self.http.clone();
        let url = format!("{}{}", self.base_url, path);

        runtime
            .spawn(async move {
                let resp = http.post(&url).json(&body).send().await?;
                let status = resp.status();

                if status.is_success() {
                    return Ok(resp.json::<T>().await?);
                }

                let text = resp.text().await.unwrap_or_default();
                Err(FfiMatrixError::Http(format!(
                    "{} - {}",
                    status.as_u16(),
                    error_message(&text)
                )))
            })
            .await
            .map_err(|error| FfiMatrixError::Init(error.to_string()))?
    }
}
