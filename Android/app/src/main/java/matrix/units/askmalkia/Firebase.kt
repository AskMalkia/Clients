package matrix.units.askmalkia

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import matrix.units.askmalkia.FfiFcmApiClient
import matrix.units.askmalkia.R
import matrix.units.askmalkia.ffiLogToLogcat

@SuppressLint("MissingFirebaseInstanceTokenRefresh")
class MuFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val fcmApiClient by lazy {
        val baseUrl = serverUri()

        FfiFcmApiClient(baseUrl)
    }

    override fun onRegistered(installationId: String) {
        ffiLogToLogcat("Registering FCM........")

        super.onRegistered(installationId)
        ffiLogToLogcat("Registered installation ID: $installationId")

        val deviceId = getOrCreateAppInstallId()

        serviceScope.launch {
            try {
                fcmApiClient.registerToken(
                    deviceId = deviceId,
                    token = installationId,
                    platform = "android"
                )
                ffiLogToLogcat("Registered token with backend for deviceId=$deviceId")
            } catch (e: Exception) {
                ffiLogToLogcat("Failed to register token with backend. $e")
            }
        }
    }


    // Called only when the app is in the FOREGROUND for "notification" messages.
    // In background/killed state, the system tray shows it automatically.
    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: return
        val body = message.notification?.body ?: ""
        showNotification(title, body)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun getOrCreateAppInstallId(): String {
        val prefs = getSharedPreferences("mu_fcm_install_prefs", Context.MODE_PRIVATE)
        val existing = prefs.getString("install_id_hex", null)
        if (existing != null) {
            return existing
        }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val createdHex = bytes.joinToString("") { "%02x".format(it) }
        prefs.edit { putString("install_id_hex", createdHex) }
        return createdHex
    }

    private fun showNotification(title: String, body: String) {
        val channelId = "default_channel"
        val channel = NotificationChannel(
            channelId, "General", NotificationManager.IMPORTANCE_HIGH
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        if (Build.VERSION.SDK_INT >= 33 &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher) // use a proper monochrome icon in production
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(this)
            .notify(System.currentTimeMillis().toInt(), notification)
    }
}