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
import matrix.units.askmalkia.WalletTransactions
import matrix.units.askmalkia.components.GlassButton
import matrix.units.askmalkia.components.LargeText
import matrix.units.askmalkia.components.SmallText
import matrix.units.askmalkia.components.StraightLinearLoader

/** 2%: surfpool's copy of a pool can lag mainnet, which Jupiter quotes from. */
private const val SLIPPAGE_BPS = 200

/** The xStock a Buy button was pressed for. */
@Immutable
data class BuyTarget(
    /** The xStock's mint address. */
    val mint: String,
    /** e.g. "NVDAX". */
    val symbol: String,
    val name: String,
)

private sealed interface BuyStep {
    data object Enter : BuyStep
    data object Quoting : BuyStep
    data class Review(val quote: FfiBuyQuote) : BuyStep
    data object Signing : BuyStep
    data object Sending : BuyStep
    data class Done(val signature: String, val received: Double) : BuyStep
    data class Failed(val message: String) : BuyStep
}

/**
 * Buys [target] with USDC: enter an amount, review Jupiter's quote, approve
 * in the wallet, then the app sends the signed transaction to [rpcUrl] and
 * waits for it to confirm. The xStock then shows in the wallet screen.
 *
 * @param owner the signed-in wallet; `null` disables buying.
 */
@Composable
fun BuyDialog(
    target: BuyTarget,
    owner: String?,
    rpcUrl: String,
    sender: ActivityResultSender,
    onDismiss: () -> Unit,
) {
    var amountText by remember { mutableStateOf("10") }
    var step by remember { mutableStateOf<BuyStep>(BuyStep.Enter) }
    val scope = rememberCoroutineScope()

    val amount = amountText.toDoubleOrNull()?.takeIf { it > 0 }
    val busy = step is BuyStep.Quoting || step is BuyStep.Signing || step is BuyStep.Sending

    fun getQuote() {
        val usdc = amount ?: return
        val wallet = owner ?: return
        scope.launch {
            step = BuyStep.Quoting
            step = try {
                BuyStep.Review(
                    ffiBuildBuyTransaction(
                        rpcUrl = rpcUrl,
                        owner = wallet,
                        outputMint = target.mint,
                        usdcAmount = usdc,
                        slippageBps = SLIPPAGE_BPS.toUShort(),
                        jupiterApiKey = null,
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BuyStep.Failed(e.message ?: "Could not get a quote")
            }
        }
    }

    fun confirm(quote: FfiBuyQuote) {
        val wallet = owner ?: return
        scope.launch {
            step = try {
                step = BuyStep.Signing
                val signed = WalletTransactions.signTransaction(sender, wallet, quote.transaction)
                step = BuyStep.Sending
                val signature = ffiSendSignedTransaction(rpcUrl, signed)
                BuyStep.Done(signature = signature, received = quote.outAmount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BuyStep.Failed(e.message ?: "The purchase failed")
            }
        }
    }

    AlertDialog(
        // Not while a step is running: the wallet or the network is working.
        onDismissRequest = { if (!busy) onDismiss() },
        title = { LargeText(text = "Buy ${target.symbol}") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (val s = step) {
                    BuyStep.Enter -> {
                        SmallText(text = target.name)
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = {
                                amountText = it.filter { c -> c.isDigit() || c == '.' }
                            },
                            label = { Text("USDC to spend") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SmallText(text = "Paid in USDC from your wallet. Slippage up to ${SLIPPAGE_BPS / 100}%.")
                        if (owner == null) {
                            SmallText(text = "Sign in with your wallet to buy.")
                        }
                    }

                    BuyStep.Quoting -> Progress("Getting a quote from Jupiter…")

                    is BuyStep.Review -> {
                        val q = s.quote
                        LargeText(text = "You get ≈ ${qty(q.outAmount)} ${target.symbol}")
                        SmallText(text = "You pay ${qty(q.usdcIn)} USDC")
                        SmallText(text = "At least ${qty(q.minOutAmount)} after slippage")
                        if (q.route.isNotBlank()) SmallText(text = "Route: ${q.route}")
                        SmallText(
                            text = String.format(
                                Locale.US,
                                "Price impact %.2f%%",
                                q.priceImpactPct
                            ),
                        )
                        SmallText(text = "Confirm soon: the quote expires in about a minute.")
                    }

                    BuyStep.Signing -> Progress("Approve the transaction in your wallet…")

                    BuyStep.Sending -> Progress("Sending and confirming…")

                    is BuyStep.Done -> {
                        LargeText(text = "Bought ≈ ${qty(s.received)} ${target.symbol}")
                        SmallText(text = "It now shows under xStocks in your wallet.")
                        SmallText(
                            text = "Transaction ${s.signature.take(6)}…${
                                s.signature.takeLast(
                                    6
                                )
                            }"
                        )
                    }

                    is BuyStep.Failed -> {
                        LargeText(text = "The purchase did not go through")
                        SmallText(text = s.message, maxLines = 6)
                    }
                }
            }
        },
        confirmButton = {
            when (val s = step) {
                BuyStep.Enter -> DialogButton(
                    text = "Get quote",
                    onClick = ::getQuote,
                    enabled = amount != null && owner != null,
                )

                is BuyStep.Review -> DialogButton(
                    text = "Confirm in wallet",
                    onClick = { confirm(s.quote) })

                is BuyStep.Done -> DialogButton(text = "Close", onClick = onDismiss)
                is BuyStep.Failed -> DialogButton(
                    text = "Try again",
                    onClick = { step = BuyStep.Enter })

                else -> Unit
            }
        },
        dismissButton = {
            when (step) {
                BuyStep.Enter, is BuyStep.Failed -> DialogButton(
                    text = "Cancel",
                    onClick = onDismiss
                )

                is BuyStep.Review -> DialogButton(text = "Back", onClick = { step = BuyStep.Enter })
                else -> Unit
            }
        },
    )
}

@Composable
private fun Progress(label: String) {
    StraightLinearLoader(modifier = Modifier.fillMaxWidth())
    SmallText(text = label)
}

@Composable
private fun DialogButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    GlassButton(
        textContent = text,
        callback = { if (enabled) onClick() },
        width = 1f,
        maxWidth = 160.dp,
        filled = enabled,
    )
}

/** Up to 6 decimals, no trailing zeros. */
private fun qty(value: Double): String =
    String.format(Locale.US, "%.6f", value).trimEnd('0').trimEnd('.')