//! Buying an xStock with USDC through Jupiter, against any Solana RPC: a
//! local surfpool fork (http://127.0.0.1:8899) or mainnet.
//!
//! Two steps, with the wallet signing in between (on the phone, over MWA):
//!
//! 1. `ffi_build_buy_transaction`: Jupiter `/swap/v2/build` returns the swap
//!    instructions and its address lookup tables; they are compiled into an
//!    unsigned v0 transaction with a recent blockhash from `rpc_url`, so the
//!    transaction is valid on that network (surfpool's blockhash for surfpool).
//! 2. `ffi_send_signed_transaction`: the wallet-signed bytes are sent to
//!    `rpc_url` and confirmed.
//!
//! Jupiter only quotes and builds; it never sends anything. The `/build`
//! (Router) path uses onchain routing only, so every route works on a fork.

use std::{collections::HashMap, str::FromStr, time::Duration};

use base64::{Engine, engine::general_purpose::STANDARD as BASE64};
use serde::Deserialize;
use solana_commitment_config::CommitmentConfig;
use solana_hash::Hash;
use solana_instruction::{AccountMeta, Instruction};
use solana_message::{AddressLookupTableAccount, VersionedMessage, v0};
use solana_pubkey::Pubkey;
use solana_rpc_client::nonblocking::rpc_client::RpcClient;
use solana_signature::Signature;
use solana_transaction::versioned::VersionedTransaction;

use crate::FfiMatrixError;

const JUPITER_BUILD_URL: &str = "https://api.jup.ag/swap/v2/build";
const USDC_MINT: &str = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
const USDC_DECIMALS: u32 = 6;
/// The largest transaction Solana accepts, in bytes.
const MAX_TRANSACTION_BYTES: usize = 1232;

// ---------------------------------------------------------------------------
// What Kotlin receives
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiBuyQuote {
    /// The unsigned transaction, ready for the wallet's `signTransactions`.
    pub transaction: Vec<u8>,
    /// USDC spent.
    pub usdc_in: f64,
    /// Expected xStock amount received, and the least it can be after slippage.
    pub out_amount: f64,
    pub min_out_amount: f64,
    pub out_decimals: u8,
    /// Price impact in percent (0.12 = 0.12%).
    pub price_impact_pct: f64,
    /// The DEXes the route goes through, e.g. "Raydium CLMM → Orca".
    pub route: String,
    /// The transaction must be sent before the chain passes this block height.
    pub last_valid_block_height: u64,
}

// ---------------------------------------------------------------------------
// Jupiter /build response (only the fields used)
// ---------------------------------------------------------------------------

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct BuildResponse {
    out_amount: String,
    other_amount_threshold: String,
    #[serde(default)]
    price_impact_pct: Option<String>,
    #[serde(default)]
    route_plan: Vec<RoutePlanStep>,
    #[serde(default)]
    compute_budget_instructions: Vec<WireInstruction>,
    #[serde(default)]
    setup_instructions: Vec<WireInstruction>,
    swap_instruction: WireInstruction,
    #[serde(default)]
    cleanup_instruction: Option<WireInstruction>,
    #[serde(default)]
    other_instructions: Vec<WireInstruction>,
    #[serde(default)]
    addresses_by_lookup_table_address: Option<HashMap<String, Vec<String>>>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct RoutePlanStep {
    swap_info: SwapInfo,
}

#[derive(Deserialize)]
struct SwapInfo {
    #[serde(default)]
    label: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireInstruction {
    program_id: String,
    accounts: Vec<WireAccount>,
    /// Base64.
    data: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireAccount {
    pubkey: String,
    is_signer: bool,
    is_writable: bool,
}

// ---------------------------------------------------------------------------
// helpers
// ---------------------------------------------------------------------------

fn err(what: &str, e: impl std::fmt::Display) -> FfiMatrixError {
    FfiMatrixError::Http(format!("{what}: {e}"))
}

/// An RPC error with its whole source chain, e.g. "the swap failed: error
/// sending request for url (…) ← client error (Connect) ← Connection refused".
/// The top-level text alone hides why a request failed.
fn rpc_err(what: &str, e: &(dyn std::error::Error + 'static)) -> FfiMatrixError {
    let mut text = format!("{what}: {e}");
    let mut source = e.source();
    while let Some(s) = source {
        text.push_str(&format!(" ← {s}"));
        source = s.source();
    }
    FfiMatrixError::Http(text)
}

fn pubkey(s: &str) -> Result<Pubkey, FfiMatrixError> {
    Pubkey::from_str(s.trim()).map_err(|e| err(&format!("invalid address {s}"), e))
}

impl WireInstruction {
    fn into_instruction(self) -> Result<Instruction, FfiMatrixError> {
        let accounts = self
            .accounts
            .into_iter()
            .map(|a| {
                Ok(AccountMeta {
                    pubkey: pubkey(&a.pubkey)?,
                    is_signer: a.is_signer,
                    is_writable: a.is_writable,
                })
            })
            .collect::<Result<Vec<_>, FfiMatrixError>>()?;
        Ok(Instruction {
            program_id: pubkey(&self.program_id)?,
            accounts,
            data: BASE64
                .decode(self.data.as_bytes())
                .map_err(|e| err("bad instruction data from Jupiter", e))?,
        })
    }
}

/// Builds the unsigned transaction: compute budget, setup (creates the
/// xStock token account if needed), swap, cleanup, then anything else
/// Jupiter asked for.
fn compile_transaction(
    build: BuildResponse,
    payer: &Pubkey,
    blockhash: Hash,
) -> Result<Vec<u8>, FfiMatrixError> {
    let mut wire = build.compute_budget_instructions;
    wire.extend(build.setup_instructions);
    wire.push(build.swap_instruction);
    wire.extend(build.cleanup_instruction);
    wire.extend(build.other_instructions);
    let instructions = wire
        .into_iter()
        .map(WireInstruction::into_instruction)
        .collect::<Result<Vec<_>, _>>()?;

    // Jupiter sends the lookup tables' contents, so no RPC reads are needed.
    let lookup_tables = build
        .addresses_by_lookup_table_address
        .unwrap_or_default()
        .into_iter()
        .map(|(key, addresses)| {
            Ok(AddressLookupTableAccount {
                key: pubkey(&key)?,
                addresses: addresses
                    .iter()
                    .map(|a| pubkey(a))
                    .collect::<Result<Vec<_>, _>>()?,
            })
        })
        .collect::<Result<Vec<_>, FfiMatrixError>>()?;

    let message = v0::Message::try_compile(payer, &instructions, &lookup_tables, blockhash)
        .map_err(|e| err("could not compile the swap transaction", e))?;
    let transaction = VersionedTransaction::new_unsigned(VersionedMessage::V0(message));
    let bytes = wincode::serialize(&transaction)
        .map_err(|e| err("could not serialize the transaction", e))?;

    if bytes.len() > MAX_TRANSACTION_BYTES {
        return Err(FfiMatrixError::Http(format!(
            "the swap transaction is {} bytes, over Solana's {MAX_TRANSACTION_BYTES}; try a smaller amount",
            bytes.len()
        )));
    }
    Ok(bytes)
}

// ---------------------------------------------------------------------------
// FFI
// ---------------------------------------------------------------------------

/// Quotes and builds an unsigned transaction that buys `output_mint` (an
/// xStock) with `usdc_amount` USDC for `owner`. The wallet signs it with
/// `signTransactions`, then `ffi_send_signed_transaction` sends it.
///
/// `slippage_bps`: 50 = 0.5%. On a surfpool fork, pools can lag mainnet, so
/// 100 to 300 is safer. `jupiter_api_key` is optional (keyless works, slower).
#[uniffi::export]
pub async fn ffi_build_buy_transaction(
    rpc_url: String,
    owner: String,
    output_mint: String,
    usdc_amount: f64,
    slippage_bps: u16,
    jupiter_api_key: Option<String>,
) -> Result<FfiBuyQuote, FfiMatrixError> {
    if !(usdc_amount > 0.0) {
        return Err(FfiMatrixError::Http("enter an amount above 0".into()));
    }
    let owner_key = pubkey(&owner)?;
    let mint_key = pubkey(&output_mint)?;
    let runtime = crate::Utils::tokio_runtime()?;

    runtime
        .spawn(async move {
            let amount_raw = (usdc_amount * 10f64.powi(USDC_DECIMALS as i32)).round() as u64;

            // 1. Jupiter: quote + instructions.
            let mut request = crate::api::http_client()?
                .get(JUPITER_BUILD_URL)
                .timeout(Duration::from_secs(15))
                .query(&[
                    ("inputMint", USDC_MINT.to_string()),
                    ("outputMint", output_mint.clone()),
                    ("amount", amount_raw.to_string()),
                    ("taker", owner.clone()),
                    ("slippageBps", slippage_bps.to_string()),
                ]);
            if let Some(key) = jupiter_api_key
                .as_deref()
                .map(str::trim)
                .filter(|k| !k.is_empty())
            {
                request = request.header("x-api-key", key);
            }
            let resp = request.send().await?;
            let status = resp.status();
            let body = resp.text().await.unwrap_or_default();
            if !status.is_success() {
                let preview: String = body.chars().take(300).collect();
                return Err(FfiMatrixError::Http(format!(
                    "Jupiter could not build the swap ({}): {preview}",
                    status.as_u16()
                )));
            }
            let build: BuildResponse =
                serde_json::from_str(&body).map_err(|e| err("unexpected Jupiter response", e))?;

            // 2. The network the transaction is for: its blockhash, and the
            //    xStock's decimals (surfpool fetches the mint from mainnet).
            let rpc_url_shown = rpc_url.clone();
            let rpc = RpcClient::new_with_commitment(rpc_url, CommitmentConfig::confirmed());
            let (blockhash, last_valid_block_height) = rpc
                .get_latest_blockhash_with_commitment(CommitmentConfig::confirmed())
                .await
                .map_err(|e| {
                    rpc_err(
                        &format!("could not get a recent blockhash from {rpc_url_shown}"),
                        &e,
                    )
                })?;
            let out_decimals = rpc
                .get_token_supply(&mint_key)
                .await
                .map_err(|e| rpc_err("could not read the xStock mint", &e))?
                .decimals;

            let scale = 10f64.powi(out_decimals as i32);
            let out_amount = build.out_amount.parse::<f64>().unwrap_or(0.0) / scale;
            let min_out_amount = build.other_amount_threshold.parse::<f64>().unwrap_or(0.0) / scale;
            let price_impact_pct = build
                .price_impact_pct
                .as_deref()
                .and_then(|p| p.parse::<f64>().ok())
                .map(|p| p * 100.0)
                .unwrap_or(0.0);
            let route = build
                .route_plan
                .iter()
                .map(|s| s.swap_info.label.as_str())
                .filter(|l| !l.is_empty())
                .collect::<Vec<_>>()
                .join(" → ");

            let transaction = compile_transaction(build, &owner_key, blockhash)?;

            Ok(FfiBuyQuote {
                transaction,
                usdc_in: usdc_amount,
                out_amount,
                min_out_amount,
                out_decimals,
                price_impact_pct,
                route,
                last_valid_block_height,
            })
        })
        .await
        .map_err(|error| FfiMatrixError::Init(error.to_string()))?
}

/// Sends a wallet-signed transaction to `rpc_url` and waits for confirmation.
/// Returns the transaction signature (base58).
#[uniffi::export]
pub async fn ffi_send_signed_transaction(
    rpc_url: String,
    signed_transaction: Vec<u8>,
) -> Result<String, FfiMatrixError> {
    let transaction: VersionedTransaction = wincode::deserialize(&signed_transaction)
        .map_err(|e| err("the wallet returned an unreadable transaction", e))?;
    if transaction.signatures.is_empty()
        || transaction
            .signatures
            .iter()
            .any(|s| *s == Signature::default())
    {
        return Err(FfiMatrixError::Http(
            "the wallet did not sign the transaction".into(),
        ));
    }
    let runtime = crate::Utils::tokio_runtime()?;

    runtime
        .spawn(async move {
            let shown = rpc_url.clone();
            let rpc = RpcClient::new_with_commitment(rpc_url, CommitmentConfig::confirmed());
            rpc.send_and_confirm_transaction(&transaction)
                .await
                .map(|signature| signature.to_string())
                .map_err(|e| rpc_err(&format!("the swap failed (sent to {shown})"), &e))
        })
        .await
        .map_err(|error| FfiMatrixError::Init(error.to_string()))?
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A trimmed but real-shaped /build response: compute budget, an ATA
    /// setup, a swap that uses one lookup table, no cleanup.
    #[test]
    fn compiles_a_build_response_into_a_transaction() {
        let payer = Pubkey::new_unique();
        let ata = Pubkey::new_unique();
        let pool = Pubkey::new_unique();
        let vault = Pubkey::new_unique();
        let table = Pubkey::new_unique();
        let jupiter = "JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4";
        let body = format!(
            r#"{{
            "inputMint":"{USDC_MINT}","outputMint":"x","inAmount":"10000000",
            "outAmount":"5400000","otherAmountThreshold":"5373000","swapMode":"ExactIn",
            "slippageBps":50,"priceImpactPct":"0.0012",
            "routePlan":[{{"swapInfo":{{"ammKey":"a","label":"Raydium CLMM","inputMint":"i",
              "outputMint":"o","inAmount":"1","outAmount":"1"}},"percent":100,"bps":10000}}],
            "computeBudgetInstructions":[{{"programId":"ComputeBudget111111111111111111111111111111",
              "accounts":[],"data":"AsBcFQA="}}],
            "setupInstructions":[{{"programId":"ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL",
              "accounts":[{{"pubkey":"{payer}","isSigner":true,"isWritable":true}},
                          {{"pubkey":"{ata}","isSigner":false,"isWritable":true}}],"data":"AQ=="}}],
            "swapInstruction":{{"programId":"{jupiter}",
              "accounts":[{{"pubkey":"{payer}","isSigner":true,"isWritable":false}},
                          {{"pubkey":"{ata}","isSigner":false,"isWritable":true}},
                          {{"pubkey":"{pool}","isSigner":false,"isWritable":true}},
                          {{"pubkey":"{vault}","isSigner":false,"isWritable":true}}],
              "data":"5RfLl3rjrSoBAAAAJmQAAQ=="}},
            "cleanupInstruction":null,"otherInstructions":[],"tipInstruction":null,
            "addressesByLookupTableAddress":{{"{table}":["{pool}","{vault}"]}},
            "transactionVersion":0
        }}"#
        );
        let build: BuildResponse = serde_json::from_str(&body).unwrap();
        let bytes = compile_transaction(build, &payer, Hash::new_unique()).unwrap();

        let tx: VersionedTransaction = wincode::deserialize(&bytes).unwrap();
        assert_eq!(tx.signatures.len(), 1);
        assert_eq!(tx.signatures[0], Signature::default());
        let VersionedMessage::V0(msg) = &tx.message else {
            panic!("not v0")
        };
        assert_eq!(msg.account_keys[0], payer);
        assert_eq!(msg.instructions.len(), 3);
        // pool and vault come through the lookup table, not as static keys
        assert_eq!(msg.address_table_lookups.len(), 1);
        assert_eq!(msg.address_table_lookups[0].writable_indexes.len(), 2);
        assert!(!msg.account_keys.contains(&pool));

        // Wire format the wallet expects: compact signature count, the
        // (empty) signature slots, then the serialized message.
        let mut expected = vec![1u8];
        expected.extend([0u8; 64]);
        expected.extend(tx.message.serialize());
        assert_eq!(bytes, expected);
    }
}
