//! The one HTTP client the FFI uses for its own requests (the server,
//! Jupiter).
//!
//! reqwest 0.13 verifies certificates with `rustls-platform-verifier` by
//! default. On Android that verifier reads the system trust store through
//! Java and must first be initialised from the app's JNI context; without
//! that, building a client panics with "expected rustls-platform-verifier to
//! be initialized". Giving reqwest its own roots with `tls_certs_only` skips
//! the platform verifier entirely: certificates are checked against Mozilla's
//! root store, bundled in the binary (`webpki-root-certs`).

use std::sync::OnceLock;

use reqwest::{Certificate, Client};

use crate::FfiMatrixError;

static CLIENT: OnceLock<Client> = OnceLock::new();

/// The shared client. Cheap to call: built once, then cloned (a clone
/// shares the same connection pool).
pub(crate) fn http_client() -> Result<Client, FfiMatrixError> {
    if let Some(client) = CLIENT.get() {
        return Ok(client.clone());
    }

    let roots = webpki_root_certs::TLS_SERVER_ROOT_CERTS
        .iter()
        .filter_map(|der| Certificate::from_der(der.as_ref()).ok());

    let client = Client::builder()
        .tls_certs_only(roots)
        .build()
        .map_err(|e| FfiMatrixError::Init(format!("could not build the HTTP client: {e}")))?;

    // Another thread may have won the race; either client is equivalent.
    Ok(CLIENT.get_or_init(|| client).clone())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn builds_with_bundled_roots() {
        assert!(webpki_root_certs::TLS_SERVER_ROOT_CERTS.len() > 100);
        http_client().unwrap();
        http_client().unwrap();
    }
}
