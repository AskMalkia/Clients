use jiff::Timestamp;
use std::sync::OnceLock;
use turso::Builder;

use crate::FfiMatrixError;

/// Global handle to the initialized local Turso database.
pub static APP_DB: OnceLock<turso::Database> = OnceLock::new();

const CREATE_TOKENS_TABLE_SQL: &str = r#"
CREATE TABLE IF NOT EXISTS tokens (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    address TEXT NOT NULL UNIQUE,
    token TEXT NOT NULL,
    expires_at TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now'))
)
"#;

#[derive(Debug, Clone, uniffi::Record)]
pub struct StoredToken {
    pub address: String,
    pub token: String,
    pub expires_at: String,
}

/// Access the initialized Turso database from anywhere in the crate.
pub fn app_db() -> Result<&'static turso::Database, FfiMatrixError> {
    APP_DB
        .get()
        .ok_or_else(|| FfiMatrixError::Init("Database has not been initialized".to_string()))
}

pub async fn init_database(db_path: &str) -> Result<(), FfiMatrixError> {
    let db = Builder::new_local(db_path)
        .build()
        .await
        .map_err(|e| FfiMatrixError::Init(format!("Failed to open Turso DB: {e}")))?;

    let conn = db
        .connect()
        .map_err(|e| FfiMatrixError::Init(format!("Failed to connect to Turso DB: {e}")))?;

    conn.execute(CREATE_TOKENS_TABLE_SQL, ())
        .await
        .map_err(|e| FfiMatrixError::Init(format!("Failed to create tokens table: {e}")))?;

    APP_DB
        .set(db)
        .map_err(|_| FfiMatrixError::Init("Database is already initialized".to_string()))?;

    Ok(())
}

pub async fn upsert_siws_token(
    address: &str,
    token: &str,
    expires_at: &str,
) -> Result<(), FfiMatrixError> {
    let conn = app_db()?
        .connect()
        .map_err(|e| FfiMatrixError::Init(format!("Failed to connect to Turso DB: {e}")))?;

    conn.execute(
        r#"
        INSERT INTO tokens (address, token, expires_at)
        VALUES (?1, ?2, ?3)
        ON CONFLICT(address) DO UPDATE SET
            token = excluded.token,
            expires_at = excluded.expires_at,
            created_at = strftime('%Y-%m-%dT%H:%M:%SZ', 'now')
        "#,
        (address, token, expires_at),
    )
    .await
    .map_err(|e| FfiMatrixError::Init(format!("Failed to save SIWS token: {e}")))?;

    Ok(())
}

fn is_not_expired(expires_at: &str, now: Timestamp) -> bool {
    expires_at
        .parse::<Timestamp>()
        .map(|exp| exp > now)
        .unwrap_or(false)
}

/// Returns a non-expired stored token if one exists, deleting it if expired.
/// Return `Ok(None)` from your FFI check to route the user to the SIWS login screen.
pub async fn get_valid_siws_token(
    address: Option<&str>,
) -> Result<Option<StoredToken>, FfiMatrixError> {
    let conn = app_db()?
        .connect()
        .map_err(|e| FfiMatrixError::Init(format!("Failed to connect to Turso DB: {e}")))?;

    let mut rows = match address {
        Some(addr) => {
            conn.query(
                "SELECT address, token, expires_at FROM tokens WHERE address = ?1 LIMIT 1",
                [addr],
            )
            .await
        }
        None => {
            conn.query(
                "SELECT address, token, expires_at FROM tokens ORDER BY id DESC LIMIT 1",
                (),
            )
            .await
        }
    }
    .map_err(|e| FfiMatrixError::Init(format!("Failed to query SIWS token: {e}")))?;

    let Some(row) = rows
        .next()
        .await
        .map_err(|e| FfiMatrixError::Init(format!("Failed to read SIWS token row: {e}")))?
    else {
        return Ok(None);
    };

    let row_address: String = row
        .get(0)
        .map_err(|e| FfiMatrixError::Init(format!("Invalid address column: {e}")))?;
    let token: String = row
        .get(1)
        .map_err(|e| FfiMatrixError::Init(format!("Invalid token column: {e}")))?;
    let expires_at: String = row
        .get(2)
        .map_err(|e| FfiMatrixError::Init(format!("Invalid expires_at column: {e}")))?;

    if !is_not_expired(&expires_at, Timestamp::now()) {
        let _ = conn
            .execute(
                "DELETE FROM tokens WHERE address = ?1",
                [row_address.as_str()],
            )
            .await;
        return Ok(None);
    }

    Ok(Some(StoredToken {
        address: row_address,
        token,
        expires_at,
    }))
}

pub async fn clear_siws_tokens(address: Option<&str>) -> Result<(), FfiMatrixError> {
    let conn = app_db()?
        .connect()
        .map_err(|e| FfiMatrixError::Init(format!("Failed to connect to Turso DB: {e}")))?;

    match address {
        Some(addr) => {
            conn.execute("DELETE FROM tokens WHERE address = ?1", [addr])
                .await
        }
        None => conn.execute("DELETE FROM tokens", ()).await,
    }
    .map_err(|e| FfiMatrixError::Init(format!("Failed to clear SIWS tokens: {e}")))?;

    Ok(())
}
