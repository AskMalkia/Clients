package matrix.units.askmalkia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import matrix.units.askmalkia.components.GlassButton
import matrix.units.askmalkia.components.LargeText
import matrix.units.askmalkia.components.SmallText
import matrix.units.askmalkia.components.StraightLinearLoader

/** 2%: surfpool's copy of a pool can lag mainnet, which Jupiter quotes from. */
private const val SELL_SLIPPAGE_BPS = 200

/** The xStock a Sell button was pressed for, with what the wallet holds. */
@Immutable
data class SellTarget(
    /** The xStock's mint address. */
    val mint: String,
    /** e.g. "AAPLX". */
    val symbol: String,
    val name: String,
    /** The balance as the wallet shows it, e.g. "0.0412". */
    val held: String,
)

private sealed interface SellStep {
    data object Enter : SellStep
    data object Quoting : SellStep
    data class Review(val quote: FfiSellQuote) : SellStep
    data object Signing : SellStep
    data object Sending : SellStep
    data class Done(val signature: String, val received: Double) : SellStep
    data class Failed(val message: String) : SellStep
}

/**
 * Sells [target] for USDC: enter an amount (the full balance by default),
 * review Jupiter's quote, approve in the wallet, then the app sends the
 * signed transaction to [rpcUrl] and waits for it to confirm.
 *
 * @param owner the signed-in wallet; `null` disables selling.
 * @param onDismiss called with `true` when a sale went through, so the
 *   caller can refresh its balances.
 */
@Composable
fun SellDialog(
    target: SellTarget,
    owner: String?,
    rpcUrl: String,
    sender: ActivityResultSender,
    onDismiss: (sold: Boolean) -> Unit,
) {
    var amountText by remember { mutableStateOf(target.held) }
    var step by remember { mutableStateOf<SellStep>(SellStep.Enter) }
    val scope = rememberCoroutineScope()

    val amount = amountText.toDoubleOrNull()?.takeIf { it > 0 }
    val busy = step is SellStep.Quoting || step is SellStep.Signing || step is SellStep.Sending
    val sold = step is SellStep.Done

    fun getQuote() {
        val tokens = amount ?: return
        val wallet = owner ?: return
        scope.launch {
            step = SellStep.Quoting
            step = try {
                SellStep.Review(
                    ffiBuildSellTransaction(
                        rpcUrl = rpcUrl,
                        owner = wallet,
                        inputMint = target.mint,
                        tokenAmount = tokens,
                        slippageBps = SELL_SLIPPAGE_BPS.toUShort(),
                        jupiterApiKey = null,
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SellStep.Failed(e.message ?: "Could not get a quote")
            }
        }
    }

    fun confirm(quote: FfiSellQuote) {
        val wallet = owner ?: return
        scope.launch {
            step = try {
                step = SellStep.Signing
                val signed = WalletTransactions.signTransaction(sender, wallet, quote.transaction)
                step = SellStep.Sending
                val signature = ffiSendSignedTransaction(rpcUrl, signed)
                SellStep.Done(signature = signature, received = quote.usdcOut)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SellStep.Failed(e.message ?: "The sale failed")
            }
        }
    }

    AlertDialog(
        // Not while a step is running: the wallet or the network is working.
        onDismissRequest = { if (!busy) onDismiss(sold) },
        title = { LargeText(text = "Sell ${target.symbol}") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (val s = step) {
                    SellStep.Enter -> {
                        SmallText(text = target.name)
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = {
                                amountText = it.filter { c -> c.isDigit() || c == '.' }
                            },
                            label = { Text("${target.symbol} to sell") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SmallText(text = "You hold ${target.held} ${target.symbol}.")
                        if (amountText != target.held) {
                            SellDialogButton(
                                text = "Sell all",
                                onClick = { amountText = target.held })
                        }
                        SmallText(
                            text = "Paid out in USDC to your wallet. " +
                                    "Slippage up to ${SELL_SLIPPAGE_BPS / 100}%.",
                        )
                        if (owner == null) {
                            SmallText(text = "Sign in with your wallet to sell.")
                        }
                    }

                    SellStep.Quoting -> SellProgress("Getting a quote from Jupiter…")

                    is SellStep.Review -> {
                        val q = s.quote
                        LargeText(text = "You get ≈ ${sellQty(q.usdcOut)} USDC")
                        SmallText(
                            text = "You sell ${sellQty(q.tokenIn)} ${target.symbol}" +
                                    if (q.sellsAll) " (all of it)" else "",
                        )
                        SmallText(text = "At least ${sellQty(q.minUsdcOut)} USDC after slippage")
                        if (q.route.isNotBlank()) SmallText(text = "Route: ${q.route}")
                        SmallText(
                            text = String.format(
                                Locale.US,
                                "Price impact %.2f%%",
                                q.priceImpactPct,
                            ),
                        )
                        SmallText(text = "Confirm soon: the quote expires in about a minute.")
                    }

                    SellStep.Signing -> SellProgress("Approve the transaction in your wallet…")

                    SellStep.Sending -> SellProgress("Sending and confirming…")

                    is SellStep.Done -> {
                        LargeText(text = "Sold for ≈ ${sellQty(s.received)} USDC")
                        SmallText(text = "Your wallet balances update when you close this.")
                        SmallText(
                            text = "Transaction ${s.signature.take(6)}…${s.signature.takeLast(6)}",
                        )
                    }

                    is SellStep.Failed -> {
                        LargeText(text = "The sale did not go through")
                        SmallText(text = s.message, maxLines = 6)
                    }
                }
            }
        },
        confirmButton = {
            when (val s = step) {
                SellStep.Enter -> SellDialogButton(
                    text = "Get quote",
                    onClick = ::getQuote,
                    enabled = amount != null && owner != null,
                )

                is SellStep.Review -> SellDialogButton(
                    text = "Confirm in wallet",
                    onClick = { confirm(s.quote) },
                )

                is SellStep.Done -> SellDialogButton(text = "Close", onClick = { onDismiss(true) })
                is SellStep.Failed -> SellDialogButton(
                    text = "Try again",
                    onClick = { step = SellStep.Enter },
                )

                else -> Unit
            }
        },
        dismissButton = {
            when (step) {
                SellStep.Enter, is SellStep.Failed -> SellDialogButton(
                    text = "Cancel",
                    onClick = { onDismiss(false) },
                )

                is SellStep.Review -> SellDialogButton(
                    text = "Back",
                    onClick = { step = SellStep.Enter },
                )

                else -> Unit
            }
        },
    )
}

@Composable
private fun SellProgress(label: String) {
    StraightLinearLoader(modifier = Modifier.fillMaxWidth())
    SmallText(text = label)
}

@Composable
private fun SellDialogButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    GlassButton(
        textContent = text,
        callback = { if (enabled) onClick() },
        width = 1f,
        maxWidth = 160.dp,
        filled = enabled,
    )
}

/** Up to 6 decimals, no trailing zeros. */
private fun sellQty(value: Double): String =
    String.format(Locale.US, "%.6f", value).trimEnd('0').trimEnd('.')