package matrix.units.askmalkia

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import matrix.units.askmalkia.Permissions.AppPermission
import matrix.units.askmalkia.Permissions.NotificationPermissionScreen
import matrix.units.askmalkia.Permissions.isPermissionGranted
import matrix.units.askmalkia.components.TestComponents
import matrix.units.askmalkia.ui.theme.AskMalkiaTheme

class MainActivity : ComponentActivity() {
    init {
        System.loadLibrary("matrix_logic")
    }

    val rootActivity = this

    private val notificationPermission = AppPermission.notifications()
    private var hasNotificationPermission by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshNotificationPermission()

        setContent {
            AskMalkiaTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    innerPadding;

                    Surface() {
                        if (!hasNotificationPermission) {
                            NotificationPermissionScreen(
                                onPermissionGranted = {
                                    hasNotificationPermission = true
                                }
                            )
                        } else {

                            LaunchedEffect(Unit) {
                                try {
                                    ffiHealthCheck(BuildConfig.DEBUG)
                                    ffiLogToLogcat("Health check OK")
                                } catch (e: Exception) {
                                    ffiLogToLogcat("Health check failed: ${e::class.simpleName}: ${e.message}")
                                }
                            }

                            TestComponents()
                        }
//                        Init(mainActivity = rootActivity, innerPadding)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNotificationPermission()
    }

    private fun refreshNotificationPermission() {
        hasNotificationPermission = Build.VERSION.SDK_INT < notificationPermission.minApiLevel ||
                isPermissionGranted(notificationPermission.permission)
    }
}