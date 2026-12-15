//! Buying an xStock with USDC, and selling it back for USDC, through Jupiter,
//! against any Solana RPC: a local surfpool fork (http://127.0.0.1:8899) or
//! mainnet.
//!
//! Two steps, with the wallet signing in between (on the phone, over MWA):
//!
//! 1. `ffi_build_buy_transaction` / `ffi_build_sell_transaction`: Jupiter
//!    `/swap/v2/build` returns the swap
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

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiSellQuote {
    /// The unsigned transaction, ready for the wallet's `signTransactions`.
    pub transaction: Vec<u8>,
    /// xStock amount sold, as the wallet shows it.
    pub token_in: f64,
    /// `true` when this sells the whole balance (nothing is left behind).
    pub sells_all: bool,
    /// Expected USDC received, and the least it can be after slippage.
    pub usdc_out: f64,
    pub min_usdc_out: f64,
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

/// A failed send with the simulation logs written out. The plain error only
/// says "N log messages"; the lines that matter are the program that failed,
/// what it logged just before it failed, and the instruction it was in.
fn send_err(rpc_url: &str, e: &solana_rpc_client_api::client_error::Error) -> FfiMatrixError {
    use solana_rpc_client_api::{
        client_error::ErrorKind,
        request::{RpcError, RpcResponseErrorData},
    };
    let logs = match e.kind() {
        ErrorKind::RpcError(RpcError::RpcResponseError {
            data: RpcResponseErrorData::SendTransactionPreflightFailure(sim),
            ..
        }) => sim.logs.clone().unwrap_or_default(),
        _ => Vec::new(),
    };
    let FfiMatrixError::Http(mut text) =
        rpc_err(&format!("the swap failed (sent to {rpc_url})"), e)
    else {
        unreachable!()
    };
    if !logs.is_empty() {
        // The interesting part is at the end: the innermost program that
        // failed and the lines it logged right before.
        let tail = logs.len().saturating_sub(12);
        text.push_str("\n\nLast program logs:\n");
        for line in &logs[tail..] {
            text.push_str(line);
            text.push('\n');
        }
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

/// Jupiter `/swap/v2/build`: a quote for `amount_raw` of `input_mint` into
/// `output_mint`, with the instructions to do it as `taker`.
async fn jupiter_build(
    input_mint: &str,
    output_mint: &str,
    amount_raw: u64,
    taker: &str,
    slippage_bps: u16,
    jupiter_api_key: Option<&str>,
) -> Result<BuildResponse, FfiMatrixError> {
    let mut request = crate::api::http_client()?
        .get(JUPITER_BUILD_URL)
        .timeout(Duration::from_secs(15))
        .query(&[
            ("inputMint", input_mint.to_string()),
            ("outputMint", output_mint.to_string()),
            ("amount", amount_raw.to_string()),
            ("taker", taker.to_string()),
            ("slippageBps", slippage_bps.to_string()),
        ]);
    if let Some(key) = jupiter_api_key.map(str::trim).filter(|k| !k.is_empty()) {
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
    serde_json::from_str(&body).map_err(|e| err("unexpected Jupiter response", e))
}

/// A recent blockhash from `rpc` (the network the transaction is for) and
/// the block height it stays valid until.
async fn latest_blockhash(rpc: &RpcClient, rpc_url: &str) -> Result<(Hash, u64), FfiMatrixError> {
    rpc.get_latest_blockhash_with_commitment(CommitmentConfig::confirmed())
        .await
        .map_err(|e| {
            rpc_err(
                &format!("could not get a recent blockhash from {rpc_url}"),
                &e,
            )
        })
}

impl BuildResponse {
    /// In percent (0.12 = 0.12%).
    fn price_impact_pct(&self) -> f64 {
        self.price_impact_pct
            .as_deref()
            .and_then(|p| p.parse::<f64>().ok())
            .map(|p| p * 100.0)
            .unwrap_or(0.0)
    }

    /// "Raydium CLMM → Orca".
    fn route(&self) -> String {
        self.route_plan
            .iter()
            .map(|s| s.swap_info.label.as_str())
            .filter(|l| !l.is_empty())
            .collect::<Vec<_>>()
            .join(" → ")
    }

    /// `(expected, minimum after slippage)` of the output, in whole tokens.
    fn out_amounts(&self, out_decimals: u8) -> (f64, f64) {
        let scale = 10f64.powi(out_decimals as i32);
        (
            self.out_amount.parse::<f64>().unwrap_or(0.0) / scale,
            self.other_amount_threshold.parse::<f64>().unwrap_or(0.0) / scale,
        )
    }
}

/// How many base units to sell for `amount` (whole tokens, as the wallet
/// shows them), given the balance held: raw units and the wallet's amount.
///
/// Worked out as a share of the raw balance instead of `amount * 10^decimals`
/// because xStocks are Token-2022 with a scaled UI amount (a multiplier for
/// splits and dividends), so the shown amount is not raw / 10^decimals.
/// Selling the shown balance or more sells all of it, leaving no dust.
fn sell_amount_raw(
    amount: f64,
    held_raw: u64,
    held_ui: f64,
) -> Result<(u64, bool), FfiMatrixError> {
    if !(amount > 0.0) {
        return Err(FfiMatrixError::Http("enter an amount above 0".into()));
    }
    if held_raw == 0 || !(held_ui > 0.0) {
        return Err(FfiMatrixError::Http(
            "this wallet holds none of this xStock".into(),
        ));
    }
    // A hair over the balance (rounding in the text field) still means "all".
    if amount >= held_ui * (1.0 - 1e-9) {
        if amount > held_ui * 1.000_001 {
            return Err(FfiMatrixError::Http(format!(
                "you hold {held_ui}; enter that or less"
            )));
        }
        return Ok((held_raw, true));
    }
    let raw = ((held_raw as f64) * (amount / held_ui)).floor() as u64;
    if raw == 0 {
        return Err(FfiMatrixError::Http(
            "that amount is too small to sell".into(),
        ));
    }
    Ok((raw.min(held_raw), raw >= held_raw))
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
    let rpc_url = crate::api::wallet::device_rpc_url(&rpc_url);
    let owner_key = pubkey(&owner)?;
    let mint_key = pubkey(&output_mint)?;
    let runtime = crate::Utils::tokio_runtime()?;

    runtime
        .spawn(async move {
            let amount_raw = (usdc_amount * 10f64.powi(USDC_DECIMALS as i32)).round() as u64;

            // 1. Jupiter: quote + instructions.
            let build = jupiter_build(
                USDC_MINT,
                &output_mint,
                amount_raw,
                &owner,
                slippage_bps,
                jupiter_api_key.as_deref(),
            )
            .await?;

            // 2. The network the transaction is for: its blockhash, and the
            //    xStock's decimals (surfpool fetches the mint from mainnet).
            let rpc =
                RpcClient::new_with_commitment(rpc_url.clone(), CommitmentConfig::confirmed());
            let (blockhash, last_valid_block_height) = latest_blockhash(&rpc, &rpc_url).await?;
            let out_decimals = rpc
                .get_token_supply(&mint_key)
                .await
                .map_err(|e| rpc_err("could not read the xStock mint", &e))?
                .decimals;

            let (out_amount, min_out_amount) = build.out_amounts(out_decimals);
            let price_impact_pct = build.price_impact_pct();
            let route = build.route();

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

/// Quotes and builds an unsigned transaction that sells `token_amount` of
/// `input_mint` (an xStock, in whole tokens as the wallet shows them) for
/// USDC, for `owner`. The wallet signs it with `signTransactions`, then
/// `ffi_send_signed_transaction` sends it, the same as a buy.
///
/// The balance is read from `rpc_url` first: entering the full balance (or
/// the wallet's shown amount) sells all of it.
#[uniffi::export]
pub async fn ffi_build_sell_transaction(
    rpc_url: String,
    owner: String,
    input_mint: String,
    token_amount: f64,
    slippage_bps: u16,
    jupiter_api_key: Option<String>,
) -> Result<FfiSellQuote, FfiMatrixError> {
    let rpc_url = crate::api::wallet::device_rpc_url(&rpc_url);
    let owner_key = pubkey(&owner)?;
    let mint_key = pubkey(&input_mint)?;
    let runtime = crate::Utils::tokio_runtime()?;

    runtime
        .spawn(async move {
            let rpc =
                RpcClient::new_with_commitment(rpc_url.clone(), CommitmentConfig::confirmed());

            // 1. What the wallet holds of this xStock, on this network. The
            //    largest account is the one Jupiter sells from (the ATA).
            let accounts = rpc
                .get_token_accounts_by_owner(
                    &owner_key,
                    solana_rpc_client_api::request::TokenAccountsFilter::Mint(mint_key),
                )
                .await
                .map_err(|e| rpc_err("could not read your xStock balance", &e))?;
            let held = accounts
                .iter()
                .filter_map(|keyed| match &keyed.account.data {
                    solana_account_decoder_client_types::UiAccountData::Json(parsed) => {
                        crate::api::wallet::parse_token_account(&keyed.pubkey, &parsed.parsed, true)
                    }
                    _ => None,
                })
                .max_by_key(|t| t.amount_raw.parse::<u64>().unwrap_or(0))
                .ok_or_else(|| {
                    FfiMatrixError::Http("this wallet holds none of this xStock".into())
                })?;
            let held_raw = held.amount_raw.parse::<u64>().unwrap_or(0);
            let (amount_raw, sells_all) =
                sell_amount_raw(token_amount, held_raw, held.ui_amount_value)?;
            let token_in = if sells_all {
                held.ui_amount_value
            } else {
                token_amount
            };

            // 2. Jupiter: quote + instructions, xStock -> USDC.
            let build = jupiter_build(
                &input_mint,
                USDC_MINT,
                amount_raw,
                &owner,
                slippage_bps,
                jupiter_api_key.as_deref(),
            )
            .await?;

            // 3. A blockhash from the network the transaction is for.
            let (blockhash, last_valid_block_height) = latest_blockhash(&rpc, &rpc_url).await?;

            let (usdc_out, min_usdc_out) = build.out_amounts(USDC_DECIMALS as u8);
            let price_impact_pct = build.price_impact_pct();
            let route = build.route();
            let transaction = compile_transaction(build, &owner_key, blockhash)?;

            Ok(FfiSellQuote {
                transaction,
                token_in,
                sells_all,
                usdc_out,
                min_usdc_out,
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
    let rpc_url = crate::api::wallet::device_rpc_url(&rpc_url);
    let runtime = crate::Utils::tokio_runtime()?;

    runtime
        .spawn(async move {
            let shown = rpc_url.clone();
            let rpc = RpcClient::new_with_commitment(rpc_url, CommitmentConfig::confirmed());
            rpc.send_and_confirm_transaction(&transaction)
                .await
                .map(|signature| signature.to_string())
                .map_err(|e| send_err(&shown, &e))
        })
        .await
        .map_err(|error| FfiMatrixError::Init(error.to_string()))?
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sell_amounts() {
        // 1.5 tokens held, 8 decimals, no multiplier.
        assert_eq!(
            sell_amount_raw(1.5, 150_000_000, 1.5).unwrap(),
            (150_000_000, true)
        );
        assert_eq!(
            sell_amount_raw(0.5, 150_000_000, 1.5).unwrap(),
            (50_000_000, false)
        );
        // A scaled UI amount: shown 3.0 for 1.5 raw tokens (multiplier 2).
        assert_eq!(
            sell_amount_raw(1.0, 150_000_000, 3.0).unwrap(),
            (50_000_000, false)
        );
        assert_eq!(
            sell_amount_raw(3.0, 150_000_000, 3.0).unwrap(),
            (150_000_000, true)
        );
        // More than held, zero, nothing held.
        assert!(sell_amount_raw(2.0, 150_000_000, 1.5).is_err());
        assert!(sell_amount_raw(0.0, 150_000_000, 1.5).is_err());
        assert!(sell_amount_raw(1.0, 0, 0.0).is_err());
    }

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
