package matrix.units.askmalkia

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The signed-in wallet address, readable from anywhere in the app.
 * Set by SIWS on sign-in, cleared on sign-out. `null` while signed out.
 *
 * Plain code:   CurrentWallet.address
 * Compose:      val address by CurrentWallet.addressFlow.collectAsState()
 */
object CurrentWallet {
    private val _address = MutableStateFlow<String?>(null)

    /** Watch this from Compose to react to sign-in and sign-out. */
    val addressFlow: StateFlow<String?> = _address.asStateFlow()

    /** The current address, for plain (non-Compose) code. */
    val address: String?
        get() = _address.value

    fun set(address: String) {
        _address.value = address
    }

    fun clear() {
        _address.value = null
    }
}

/**
 * The Solana RPC every screen and dialog uses: surfpool on this device.
 * An IP, not "localhost" (the FFI also rewrites "localhost" to this IP,
 * because the name cannot be looked up from Rust on Android).
 */
const val RPC_URL = "http://127.0.0.1:8899"