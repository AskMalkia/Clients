package matrix.units.askmalkia

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import matrix.units.askmalkia.permissions.AppPermission
import matrix.units.askmalkia.permissions.NotificationPermissionScreen
import matrix.units.askmalkia.permissions.isPermissionGranted
import matrix.units.askmalkia.ui.theme.AskMalkiaTheme

class MainActivity : ComponentActivity() {
    init {
        System.loadLibrary("matrix_logic")
    }

    val rootActivity = this
    lateinit var activityResultSender: ActivityResultSender
        private set

    private val notificationPermission = AppPermission.notifications()
    private var hasNotificationPermission by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        activityResultSender = ActivityResultSender(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        refreshNotificationPermission()

        setContent {
            AskMalkiaTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface {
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

                                Init(
                                    mainActivity = rootActivity,
                                    activityResultSender = activityResultSender,
                                )
                            }
                        }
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