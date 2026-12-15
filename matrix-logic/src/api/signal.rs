//! Kev's buy / sell / neutral signals for the top xStocks, from the server's
//! `GET /signals/full` (each signal joined with its stock's data).

use std::time::Duration;

use reqwest::Client;
use serde::Deserialize;

use crate::FfiMatrixError;

// ---------------------------------------------------------------------------
// What Kotlin receives
// ---------------------------------------------------------------------------

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiTradeAction {
    Buy,
    Sell,
    Neutral,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiHeadline {
    pub headline: String,
    /// Per-article sentiment, -1.0 ..= 1.0.
    pub sentiment: f64,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiStockSignal {
    /// 1 = largest company market cap.
    pub rank: i64,
    /// Underlying listed ticker, e.g. "NVDA".
    pub ticker: String,
    pub company_name: String,
    /// The token's ticker, e.g. "NVDAX".
    pub onchain_ticker: String,
    /// Solana mint address.
    pub onchain_address: String,
    pub industry: Option<String>,

    pub action: FfiTradeAction,
    /// Kev's probabilities, 0.0 ..= 1.0; they add up to 1.
    pub p_buy: f64,
    pub p_sell: f64,

    /// News sentiment Kev was shown, -1.0 ..= 1.0, and its label
    /// ("positive", "negative" or "neutral").
    pub sentiment_score: f64,
    pub sentiment_label: String,
    pub articles_scored: i64,
    /// Newest first.
    pub headlines: Vec<FfiHeadline>,

    /// The real stock's price when Kev made the call (Finnhub).
    pub stock_price_usd: Option<f64>,
    /// The token's latest price and 24h change (CoinGecko).
    pub token_price_usd: Option<f64>,
    pub change_24h_pct: Option<f64>,
    /// Token price versus the stock, in percent.
    pub gap_vs_stock_pct: Option<f64>,
    pub company_market_cap_usd: Option<f64>,
    /// Latest liquidity on Solana DEXs (Jupiter).
    pub dex_liquidity_usd: Option<f64>,

    /// When Kev made this call, unix seconds.
    pub updated_at: i64,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiSignals {
    /// "loading", "ready" or "failed: ..." on the server.
    pub kev_status: String,
    /// The newest call among the signals, unix seconds.
    pub updated_at: Option<i64>,
    /// Largest company market cap first.
    pub signals: Vec<FfiStockSignal>,
}

// ---------------------------------------------------------------------------
// What the server sends (only the fields used here)
// ---------------------------------------------------------------------------

#[derive(Deserialize)]
struct WireResponse {
    #[serde(default)]
    kev_status: String,
    #[serde(default)]
    updated_at: Option<i64>,
    #[serde(default)]
    signals: Vec<WireSignal>,
}

#[derive(Deserialize)]
struct WireSignal {
    rank: i64,
    ticker: String,
    #[serde(default)]
    company_name: String,
    #[serde(default)]
    onchain_ticker: String,
    #[serde(default)]
    onchain_address: String,
    action: String,
    p_buy: f64,
    p_sell: f64,
    #[serde(default)]
    sentiment_score: f64,
    #[serde(default)]
    sentiment_label: String,
    #[serde(default)]
    articles_scored: i64,
    #[serde(default)]
    headlines: Vec<WireHeadline>,
    #[serde(default)]
    price_usd: Option<f64>,
    #[serde(default)]
    change_24h_pct: Option<f64>,
    #[serde(default)]
    stock_price_usd: Option<f64>,
    #[serde(default)]
    gap_vs_stock_pct: Option<f64>,
    #[serde(default)]
    company_market_cap_usd: Option<f64>,
    #[serde(default)]
    created_at: i64,
    /// `null` when the poller has since dropped the stock.
    #[serde(default)]
    stock: Option<WireStock>,
}

#[derive(Deserialize)]
struct WireHeadline {
    headline: String,
    #[serde(default)]
    sentiment: f64,
}

#[derive(Deserialize, Default)]
struct WireStock {
    #[serde(default)]
    cg_price_usd: Option<f64>,
    #[serde(default)]
    cg_change_24h_pct: Option<f64>,
    #[serde(default)]
    jup_liquidity_usd: Option<f64>,
    #[serde(default)]
    company_industry: Option<String>,
}

impl From<WireSignal> for FfiStockSignal {
    fn from(w: WireSignal) -> Self {
        let stock = w.stock.unwrap_or_default();
        let action = match w.action.as_str() {
            "buy" => FfiTradeAction::Buy,
            "sell" => FfiTradeAction::Sell,
            _ => FfiTradeAction::Neutral,
        };
        Self {
            rank: w.rank,
            ticker: w.ticker,
            company_name: w.company_name,
            onchain_ticker: w.onchain_ticker,
            onchain_address: w.onchain_address,
            industry: stock.company_industry,
            action,
            p_buy: w.p_buy,
            p_sell: w.p_sell,
            sentiment_score: w.sentiment_score,
            sentiment_label: w.sentiment_label,
            articles_scored: w.articles_scored,
            headlines: w
                .headlines
                .into_iter()
                .map(|h| FfiHeadline {
                    headline: h.headline,
                    sentiment: h.sentiment,
                })
                .collect(),
            stock_price_usd: w.stock_price_usd,
            // The stock row is refreshed every minute by the poller, so it is
            // fresher than the figure saved with the signal.
            token_price_usd: stock.cg_price_usd.or(w.price_usd),
            change_24h_pct: stock.cg_change_24h_pct.or(w.change_24h_pct),
            gap_vs_stock_pct: w.gap_vs_stock_pct,
            company_market_cap_usd: w.company_market_cap_usd,
            dex_liquidity_usd: stock.jup_liquidity_usd,
            updated_at: w.created_at,
        }
    }
}

// ---------------------------------------------------------------------------
// FFI
// ---------------------------------------------------------------------------

/// The current signals with their stocks' data, largest company first.
#[uniffi::export]
pub async fn ffi_fetch_signals(is_debug: bool) -> Result<FfiSignals, FfiMatrixError> {
    let runtime = crate::Utils::tokio_runtime()?;
    let url = format!("{}/signals/full", matrix_common::Utils::get_uri(is_debug));

    runtime
        .spawn(async move {
            let resp = Client::new()
                .get(&url)
                .timeout(Duration::from_secs(10))
                .send()
                .await?;

            let status = resp.status();
            let body = resp.text().await.unwrap_or_default();
            if !status.is_success() {
                return Err(FfiMatrixError::Http(format!(
                    "{} - {}",
                    status.as_u16(),
                    body
                )));
            }

            let wire: WireResponse = serde_json::from_str(&body).map_err(|e| {
                FfiMatrixError::Http(format!("unexpected response from /signals/full: {e}"))
            })?;

            Ok(FfiSignals {
                kev_status: wire.kev_status,
                updated_at: wire.updated_at,
                signals: wire.signals.into_iter().map(FfiStockSignal::from).collect(),
            })
        })
        .await
        .map_err(|error| FfiMatrixError::Init(error.to_string()))?
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A real response shape from `/signals/full`, trimmed.
    #[test]
    fn parses_signals_full() {
        let body = r#"{"kev_status":"ready","updated_at":1797333814,"count":2,"signals":[
          {"run_id":1,"rank":1,"coingecko_id":"apple-xstock","ticker":"AAPL","onchain_ticker":"AAPLX",
           "onchain_address":"mintA","company_name":"Apple Inc.","action":"sell","p_buy":0.389,"p_sell":0.611,
           "buy_threshold":0.5,"neutral_margin":0.1,"temperature":2.3,"sentiment_score":-0.12,
           "sentiment_label":"neutral","articles_scored":4,"price_usd":200.0,"change_24h_pct":0.8,
           "market_cap_usd":5e7,"company_market_cap_usd":3.0e12,"stock_price_usd":199.0,
           "gap_vs_stock_pct":0.5,"avg_dollar_volume_usd":1e10,
           "headlines":[{"headline":"Apple slips","sentiment":-0.4}],"probabilities":[],
           "state":"Stock: ...","model":"kev.gguf","elapsed_ms":1679,"created_at":1797333802,
           "stock":{"coingecko_id":"apple-xstock","cg_price_usd":201.5,"cg_change_24h_pct":1.1,
                    "jup_liquidity_usd":950000.0,"company_industry":"Technology"}},
          {"run_id":1,"rank":2,"coingecko_id":"gone","ticker":"GONE","action":"buy","p_buy":0.8,
           "p_sell":0.2,"price_usd":10.0,"created_at":5,"stock":null}
        ]}"#;
        let w: WireResponse = serde_json::from_str(body).unwrap();
        let s: Vec<FfiStockSignal> = w.signals.into_iter().map(Into::into).collect();
        assert_eq!(s[0].action, FfiTradeAction::Sell);
        assert_eq!(s[0].token_price_usd, Some(201.5));
        assert_eq!(s[0].industry.as_deref(), Some("Technology"));
        assert_eq!(s[0].headlines[0].headline, "Apple slips");
        assert_eq!(s[1].action, FfiTradeAction::Buy);
        assert_eq!(s[1].token_price_usd, Some(10.0));
        assert_eq!(s[1].dex_liquidity_usd, None);
    }
}
