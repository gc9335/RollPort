package studio.rollport

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Activity recreation and the device service share one controller, card lock and PTP stream. */
class RollApplication : Application() {
    internal val connection by lazy { RollController(this) }
}

class CameraLinkService : Service() {
    private val controller get() = (application as RollApplication).connection
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val state = controller.state.value
        if (intent?.action == DISCONNECT) {
            if (intent.getIntExtra(SESSION, -1) == state.session) controller.disconnect()
            if (controller.state.value.phase != Phase.READY) stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, "相机连接", NotificationManager.IMPORTANCE_LOW
        ).apply { setShowBadge(false) })
        val reopen = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val end = PendingIntent.getService(this, state.session,
            Intent(this, CameraLinkService::class.java).setAction(DISCONNECT).putExtra(SESSION, state.session),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val channel = if (state.link == Link.USB) "USB" else "Wi-Fi · ${state.wifiMode}"
        val note = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_link_notification)
            .setContentTitle("${state.camera} 已连接")
            .setContentText("$channel   ·   返回相册")
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(reopen).setOnlyAlertOnce(true).setSilent(true).setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "断开相机", end).build()
        try {
            ServiceCompat.startForeground(this, 30, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            if (state.phase != Phase.READY) stopSelf(startId)
            else controller.serviceActive(true)
        } catch (_: RuntimeException) {
            controller.serviceFailed()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        controller.disconnect()
        stopSelf()
    }

    override fun onDestroy() {
        controller.serviceActive(false)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "camera-connection"
        private const val DISCONNECT = "studio.rollport.DISCONNECT"
        private const val SESSION = "session"

        internal fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, CameraLinkService::class.java))
        }

        internal fun stop(context: Context) {
            context.stopService(Intent(context, CameraLinkService::class.java))
        }
    }
}
