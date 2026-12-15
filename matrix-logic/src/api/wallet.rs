//! Balances of a wallet: SOL plus every token it holds, from any Solana RPC
//! (mainnet, devnet, or a local surfpool fork such as http://127.0.0.1:8899).
//!
//! Tokens come from both token programs: the classic SPL Token program (USDC,
//! USDT, ...) and Token-2022, which xStocks use. Names and symbols are read
//! from the mint's Token-2022 metadata extension when it has one, else from a
//! short list of well-known mints.

use std::{collections::HashMap, str::FromStr};

use serde_json::Value;
use solana_account_decoder_client_types::{UiAccountData, UiAccountEncoding};
use solana_commitment_config::CommitmentConfig;
use solana_pubkey::Pubkey;
use solana_rpc_client::nonblocking::rpc_client::RpcClient;
use solana_rpc_client_api::{config::RpcAccountInfoConfig, request::TokenAccountsFilter};

use crate::FfiMatrixError;

const LAMPORTS_PER_SOL: f64 = 1_000_000_000.0;

const TOKEN_PROGRAM: &str = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
const TOKEN_2022_PROGRAM: &str = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";

/// getMultipleAccounts accepts at most 100 addresses per call.
const MAX_ACCOUNTS_PER_CALL: usize = 100;

/// Mints with no on-chain metadata extension that are worth naming.
const KNOWN_MINTS: &[(&str, &str, &str)] = &[
    (
        "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        "USDC",
        "USD Coin",
    ),
    (
        "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
        "USDT",
        "Tether USD",
    ),
    (
        "So11111111111111111111111111111111111111112",
        "wSOL",
        "Wrapped SOL",
    ),
];

// ---------------------------------------------------------------------------
// What Kotlin receives
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiTokenBalance {
    /// The token's mint address. Match it against a signal's
    /// `onchain_address` to find the xStock it belongs to.
    pub mint: String,
    /// The wallet's token account holding it.
    pub token_account: String,
    pub symbol: Option<String>,
    pub name: Option<String>,
    /// Raw base units, as a string so no precision is lost.
    pub amount_raw: String,
    pub decimals: u8,
    /// Human amount as the RPC formats it (includes any scaled-UI multiplier).
    pub ui_amount: String,
    /// The same as a number, for sorting and arithmetic.
    pub ui_amount_value: f64,
    /// `true` for Token-2022 tokens (xStocks), `false` for classic SPL tokens.
    pub is_token_2022: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiWalletBalances {
    pub owner: String,
    pub lamports: u64,
    pub sol: f64,
    /// Non-zero balances only, largest amount first.
    pub tokens: Vec<FfiTokenBalance>,
}

// ---------------------------------------------------------------------------
// FFI
// ---------------------------------------------------------------------------

/// SOL and token balances of `owner` (base58) from `rpc_url`, e.g.
/// "http://127.0.0.1:8899" for a local surfpool. Uses the "confirmed"
/// commitment, so a swap shows up as soon as it lands.
#[uniffi::export]
pub async fn ffi_wallet_balances(
    rpc_url: String,
    owner: String,
) -> Result<FfiWalletBalances, FfiMatrixError> {
    let owner_key = Pubkey::from_str(owner.trim())
        .map_err(|e| FfiMatrixError::Http(format!("invalid wallet address {owner}: {e}")))?;
    let rpc_url = device_rpc_url(&rpc_url);
    let runtime = crate::Utils::tokio_runtime()?;

    runtime
        .spawn(async move { load_balances(&rpc_url, owner_key).await })
        .await
        .map_err(|error| FfiMatrixError::Init(error.to_string()))?
}

/// `rpc_url` with a "localhost" host replaced by "127.0.0.1".
///
/// On Android, Rust's resolver fails to look up "localhost" ("failed to
/// lookup address information"), while the IP literal needs no lookup. Every
/// RPC call in the FFI goes through this, so any screen can pass either form.
pub(crate) fn device_rpc_url(rpc_url: &str) -> String {
    let url = rpc_url.trim();
    for scheme in ["http://", "https://"] {
        if let Some(rest) = url.strip_prefix(scheme)
            && rest.len() >= 9
            && rest[..9].eq_ignore_ascii_case("localhost")
            && matches!(rest.as_bytes().get(9), None | Some(b':') | Some(b'/'))
        {
            return format!("{scheme}127.0.0.1{}", &rest[9..]);
        }
    }
    url.to_string()
}

fn rpc_err(what: &str, e: impl std::fmt::Display) -> FfiMatrixError {
    FfiMatrixError::Http(format!("{what}: {e}"))
}

async fn load_balances(rpc_url: &str, owner: Pubkey) -> Result<FfiWalletBalances, FfiMatrixError> {
    let rpc = RpcClient::new_with_commitment(rpc_url.to_string(), CommitmentConfig::confirmed());

    let lamports = rpc
        .get_balance(&owner)
        .await
        .map_err(|e| rpc_err("could not read the SOL balance", e))?;

    let mut tokens = Vec::new();
    for (program, is_2022) in [(TOKEN_PROGRAM, false), (TOKEN_2022_PROGRAM, true)] {
        let program_id = Pubkey::from_str(program).expect("valid program id");
        let accounts = rpc
            .get_token_accounts_by_owner(&owner, TokenAccountsFilter::ProgramId(program_id))
            .await
            .map_err(|e| rpc_err("could not read the token accounts", e))?;

        for keyed in accounts {
            if let UiAccountData::Json(parsed) = &keyed.account.data
                && let Some(token) = parse_token_account(&keyed.pubkey, &parsed.parsed, is_2022)
            {
                tokens.push(token);
            }
        }
    }

    // Names and symbols: one batched read of the mints. Best effort: a
    // failure here leaves the names empty rather than failing the call.
    let mints: Vec<String> = {
        let mut m: Vec<String> = tokens.iter().map(|t| t.mint.clone()).collect();
        m.sort();
        m.dedup();
        m
    };
    let metadata = load_mint_metadata(&rpc, &mints).await;
    for token in &mut tokens {
        if let Some((symbol, name)) = metadata.get(&token.mint) {
            token.symbol = symbol.clone();
            token.name = name.clone();
        } else if let Some((_, symbol, name)) =
            KNOWN_MINTS.iter().find(|(mint, _, _)| *mint == token.mint)
        {
            token.symbol = Some(symbol.to_string());
            token.name = Some(name.to_string());
        }
    }

    tokens.sort_by(|a, b| {
        b.ui_amount_value
            .partial_cmp(&a.ui_amount_value)
            .unwrap_or(std::cmp::Ordering::Equal)
    });

    Ok(FfiWalletBalances {
        owner: owner.to_string(),
        lamports,
        sol: lamports as f64 / LAMPORTS_PER_SOL,
        tokens,
    })
}

/// One token account from jsonParsed data, or `None` when it is empty or not
/// a token account.
pub(crate) fn parse_token_account(
    address: &str,
    parsed: &Value,
    is_2022: bool,
) -> Option<FfiTokenBalance> {
    let info = parsed.get("info")?;
    let mint = info.get("mint")?.as_str()?.to_string();
    let amount = info.get("tokenAmount")?;

    let amount_raw = amount.get("amount")?.as_str()?.to_string();
    if amount_raw == "0" {
        return None;
    }
    let decimals = amount.get("decimals")?.as_u64()? as u8;
    let ui_amount = amount
        .get("uiAmountString")
        .and_then(Value::as_str)
        .map(str::to_string)
        .unwrap_or_else(|| {
            let raw: f64 = amount_raw.parse().unwrap_or(0.0);
            (raw / 10f64.powi(decimals as i32)).to_string()
        });
    let ui_amount_value = ui_amount.parse().unwrap_or(0.0);

    Some(FfiTokenBalance {
        mint,
        token_account: address.to_string(),
        symbol: None,
        name: None,
        amount_raw,
        decimals,
        ui_amount,
        ui_amount_value,
        is_token_2022: is_2022,
    })
}

/// `mint -> (symbol, name)` from each mint's Token-2022 metadata extension.
async fn load_mint_metadata(
    rpc: &RpcClient,
    mints: &[String],
) -> HashMap<String, (Option<String>, Option<String>)> {
    let mut out = HashMap::new();
    let keys: Vec<Pubkey> = mints
        .iter()
        .filter_map(|m| Pubkey::from_str(m).ok())
        .collect();

    for chunk in keys.chunks(MAX_ACCOUNTS_PER_CALL) {
        let config = RpcAccountInfoConfig {
            encoding: Some(UiAccountEncoding::JsonParsed),
            ..RpcAccountInfoConfig::default()
        };
        let Ok(response) = rpc
            .get_multiple_ui_accounts_with_config(chunk, config)
            .await
        else {
            continue;
        };
        for (key, account) in chunk.iter().zip(response.value) {
            let Some(account) = account else { continue };
            if let UiAccountData::Json(parsed) = &account.data
                && let Some(meta) = parse_mint_metadata(&parsed.parsed)
            {
                out.insert(key.to_string(), meta);
            }
        }
    }
    out
}

/// `(symbol, name)` from a jsonParsed mint's `tokenMetadata` extension.
fn parse_mint_metadata(parsed: &Value) -> Option<(Option<String>, Option<String>)> {
    let extensions = parsed.get("info")?.get("extensions")?.as_array()?;
    let state = extensions
        .iter()
        .find(|e| e.get("extension").and_then(Value::as_str) == Some("tokenMetadata"))?
        .get("state")?;
    let text = |key: &str| {
        state
            .get(key)
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string)
    };
    Some((text("symbol"), text("name")))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn parses_a_token_2022_account() {
        let parsed = json!({
            "type": "account",
            "info": {
                "isNative": false,
                "mint": "Xsc9qvGR1efVDFGLrVsmkzv3qi45LTBjeUKSPmx9qEh",
                "owner": "4gYmprmBpuHGDhsY7rXtvHqznGEdVR4YChR6bybXWacM",
                "state": "initialized",
                "tokenAmount": {"amount": "2500000000", "decimals": 8,
                                "uiAmount": 25.0, "uiAmountString": "25"}
            }
        });
        let t = parse_token_account("acct", &parsed, true).unwrap();
        assert_eq!(t.amount_raw, "2500000000");
        assert_eq!(t.decimals, 8);
        assert_eq!(t.ui_amount, "25");
        assert_eq!(t.ui_amount_value, 25.0);
        assert!(t.is_token_2022);
    }

    #[test]
    fn localhost_becomes_an_ip() {
        assert_eq!(
            device_rpc_url("http://localhost:8899"),
            "http://127.0.0.1:8899"
        );
        assert_eq!(
            device_rpc_url(" http://LocalHost:8899/ "),
            "http://127.0.0.1:8899/"
        );
        assert_eq!(
            device_rpc_url("http://127.0.0.1:8899"),
            "http://127.0.0.1:8899"
        );
        assert_eq!(
            device_rpc_url("https://api.mainnet-beta.solana.com"),
            "https://api.mainnet-beta.solana.com"
        );
        assert_eq!(
            device_rpc_url("http://localhost.example.com"),
            "http://localhost.example.com"
        );
    }

    #[test]
    fn skips_empty_accounts() {
        let parsed = json!({"info": {"mint": "m", "tokenAmount":
            {"amount": "0", "decimals": 6, "uiAmountString": "0"}}});
        assert!(parse_token_account("acct", &parsed, false).is_none());
    }

    #[test]
    fn reads_token_2022_metadata() {
        let parsed = json!({
            "type": "mint",
            "info": {
                "decimals": 8,
                "extensions": [
                    {"extension": "metadataPointer", "state": {}},
                    {"extension": "tokenMetadata", "state":
                        {"name": "NVIDIA xStock", "symbol": "NVDAx", "uri": "https://..."}}
                ]
            }
        });
        let (symbol, name) = parse_mint_metadata(&parsed).unwrap();
        assert_eq!(symbol.as_deref(), Some("NVDAx"));
        assert_eq!(name.as_deref(), Some("NVIDIA xStock"));
    }
}
