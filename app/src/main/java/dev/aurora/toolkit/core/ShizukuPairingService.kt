package dev.aurora.toolkit.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import dev.aurora.toolkit.MainActivity
import java.net.NetworkInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal const val ADB_CONNECT_SERVICE = "_adb-tls-connect._tcp."
private const val PAIR_SERVICE = "_adb-tls-pairing._tcp."
private const val CHANNEL = "shizuku_pairing"
private const val NOTIFICATION_ID = 25
private const val CODE = "pairing_code"
private const val REPLY = "reply"

@Suppress("DEPRECATION")
internal data class LocalAdbEndpoint(val address: String, val port: Int) {
    val socketAddress: String get() = if (':' in address) "[$address]:$port" else "$address:$port"
}

internal suspend fun findLocalAdbEndpoint(context: Context, serviceType: String, timeout: Long): LocalAdbEndpoint? {
    val manager = context.getSystemService(NsdManager::class.java) ?: return null
    val seen = Channel<NsdServiceInfo>(Channel.UNLIMITED)
    val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) { seen.close() }
        override fun onStartDiscoveryFailed(type: String, error: Int) { seen.close() }
        override fun onStopDiscoveryFailed(type: String, error: Int) { seen.close() }
        override fun onServiceLost(service: NsdServiceInfo) = Unit
        override fun onServiceFound(service: NsdServiceInfo) { seen.trySend(service) }
    }
    return try {
        manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        withTimeoutOrNull(timeout) {
            for (service in seen) {
                val info = withTimeoutOrNull(3_000) {
                    suspendCancellableCoroutine<NsdServiceInfo?> { continuation ->
                        val resolver = object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                                if (continuation.isActive) continuation.resume(null)
                            }
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                if (continuation.isActive) continuation.resume(info)
                            }
                        }
                        if (runCatching { manager.resolveService(service, resolver) }.isFailure && continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                } ?: continue
                val address = info.host ?: continue
                val isLocal = address.isLoopbackAddress ||
                    runCatching { NetworkInterface.getByInetAddress(address) != null }.getOrDefault(false)
                if (isLocal && info.port in 1..65535) return@withTimeoutOrNull LocalAdbEndpoint(address.hostAddress ?: continue, info.port)
            }
            null
        }
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } finally {
        runCatching { manager.stopServiceDiscovery(listener) }
        seen.cancel()
    }
}

internal suspend fun findLocalAdbPort(context: Context, serviceType: String, timeout: Long): Int? =
    findLocalAdbEndpoint(context, serviceType, timeout)?.port

class ShizukuPairingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val replies = Channel<String>(Channel.CONFLATED)
    private var active = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == REPLY) {
            if (active) RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CODE)?.let {
                replies.trySend(it.toString().trim())
            } else stopSelf()
            return START_NOT_STICKY
        }
        if (active) return START_NOT_STICKY
        active = true
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Shizuku pairing", NotificationManager.IMPORTANCE_HIGH))
        startForeground(NOTIFICATION_ID, notification("Open Wireless debugging → Pair device with pairing code."))
        scope.launch {
            try {
                var pairingEndpoint = findLocalAdbEndpoint(this@ShizukuPairingService, PAIR_SERVICE, 120_000)
                if (pairingEndpoint == null) {
                    EmbeddedShizuku.reportStatus("No pairing dialog was detected on this phone. Try pairing again.")
                    return@launch
                }
                var paired = false
                while (!paired) {
                    notifications.notify(NOTIFICATION_ID, notification("Reply with the six-digit pairing code.", allowReply = true))
                    val code = withTimeoutOrNull(90_000) { replies.receive() }
                    if (code == null) {
                        EmbeddedShizuku.reportStatus("No code received. Open a new pairing dialog and try again.")
                        return@launch
                    }
                    if (code.length == 6 && code.all { it in '0'..'9' }) {
                        notifications.notify(NOTIFICATION_ID, notification("Pairing this phone…"))
                        val endpoint = pairingEndpoint ?: return@launch
                        paired = EmbeddedShizuku.pair(this@ShizukuPairingService, endpoint, code)
                        if (!paired) {
                            notifications.notify(NOTIFICATION_ID, notification("Open a fresh pairing dialog to get a new code."))
                            pairingEndpoint = null
                            val deadline = android.os.SystemClock.elapsedRealtime() + 45_000
                            while (pairingEndpoint == null && android.os.SystemClock.elapsedRealtime() < deadline) {
                                pairingEndpoint = findLocalAdbEndpoint(this@ShizukuPairingService, PAIR_SERVICE, 3_000)
                                    ?.takeIf { it != endpoint }
                                if (pairingEndpoint == null) kotlinx.coroutines.delay(500)
                            }
                            if (pairingEndpoint == null) return@launch
                        }
                    }
                }
                val port = findLocalAdbPort(this@ShizukuPairingService, ADB_CONNECT_SERVICE, 15_000)
                if (port == null) EmbeddedShizuku.reportStatus("Paired. Turn on Wireless debugging, then tap Start wireless.")
                else EmbeddedShizuku.start(this@ShizukuPairingService, EmbeddedStart.WIRELESS, port)
            } finally {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(message: String, allowReply: Boolean = false): Notification {
        val open = PendingIntent.getActivity(this, 25, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Shizuku wireless pairing")
            .setContentText(message)
            .setOnlyAlertOnce(!allowReply)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setContentIntent(open)
            .setOngoing(true)
            .apply {
                if (allowReply) {
                    val reply = PendingIntent.getService(this@ShizukuPairingService, 25,
                        Intent(this@ShizukuPairingService, ShizukuPairingService::class.java).setAction(REPLY),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    val input = RemoteInput.Builder(CODE).setLabel("Six-digit pairing code").build()
                    addAction(NotificationCompat.Action.Builder(0, "Enter code", reply)
                        .addRemoteInput(input).setAllowGeneratedReplies(false).build())
                }
            }.build()
    }

    override fun onDestroy() {
        scope.cancel()
        replies.cancel()
        super.onDestroy()
    }
}
