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

/*
val owner by CurrentWallet.addressFlow.collectAsState()

owner?.let { address ->
    WalletScreen(owner = address, rpcUrl = "http://10.0.2.2:8899")
}
 */
