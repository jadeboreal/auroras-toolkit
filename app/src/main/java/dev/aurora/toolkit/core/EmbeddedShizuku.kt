package dev.aurora.toolkit.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.aurora.toolkit.MainActivity
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.shizuku.api.BinderContainer
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuApiConstants.USER_SERVICE_ARG_TOKEN
import rikka.shizuku.ShizukuProvider

private const val BINDER_KEY = "moe.shizuku.privileged.api.intent.extra.BINDER"
private const val WATCHDOG_CHANNEL = "embedded_shizuku_watchdog"

class ExternalShizukuProvider : ShizukuProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (EmbeddedShizuku.isRunning && method == METHOD_SEND_BINDER) return null
        return super.call(method, arg, extras)
    }
}

class EmbeddedShizukuProvider : ShizukuProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_SEND_BINDER && method != "sendUserService") {
            return super.call(method, arg, extras)
        }
        if (Binder.getCallingUid() !in listOf(0, 2000) || extras == null) return null
        extras.classLoader = BinderContainer::class.java.classLoader
        @Suppress("DEPRECATION")
        val binder = extras.getParcelable<BinderContainer>(BINDER_KEY)?.binder ?: return null
        if (method == METHOD_SEND_BINDER) {
            return if (EmbeddedShizuku.accept(context ?: return null, binder)) Bundle() else null
        }
        val token = extras.getString(USER_SERVICE_ARG_TOKEN) ?: return null
        val service = EmbeddedShizuku.binder.value ?: return null
        if (!service.isBinderAlive || Shizuku.getBinder() !== service) return null
        return runCatching {
            val arguments = Bundle().apply { putString(USER_SERVICE_ARG_TOKEN, token) }
            Shizuku.attachUserService(binder, arguments)
            Bundle().apply { putParcelable(BINDER_KEY, BinderContainer(service)) }
        }.getOrNull()
    }
}

enum class EmbeddedStart(val label: String) { WIRELESS("Wireless debugging"), ROOT("Root"), USB("USB debugging"), LOCAL_ADB("Authorized local ADB") }

object EmbeddedShizuku {
    private val operation = Mutex()
    private val embeddedBinder = MutableStateFlow<IBinder?>(null)
    val binder = embeddedBinder.asStateFlow()
    private val messages = MutableStateFlow<String?>(null)
    val status = messages.asStateFlow()
    val isRunning get() = embeddedBinder.value?.isBinderAlive == true
    private fun preferences(context: Context) = context.getSharedPreferences("embedded_shizuku", Context.MODE_PRIVATE)
    private fun setting(context: Context, key: String) = preferences(context).getBoolean(key, false)

    fun watchdogEnabled(context: Context) = setting(context, "watchdog")
    fun bootEnabled(context: Context) = setting(context, "boot")
    fun wasEnabled(context: Context) = setting(context, "started")

    fun accept(context: Context, binder: IBinder): Boolean {
        if (isRunning) return embeddedBinder.value == binder
        if (Shizuku.pingBinder()) return false
        try {
            binder.linkToDeath({ embeddedBinder.compareAndSet(binder, null) }, 0)
        } catch (_: android.os.RemoteException) {
            return false
        }
        Shizuku.onBinderReceived(binder, context.packageName)
        embeddedBinder.value = binder
        messages.value = "Service running"
        return true
    }

    private fun launchCommand(context: Context): String {
        val apk = quote(context.applicationInfo.sourceDir)
        val library = quote(context.applicationInfo.nativeLibraryDir)
        val vmArgs = if (android.os.Build.VERSION.SDK_INT >= 28) "-XjdwpProvider:none" else ""
        return """
            umask 077
            log=$(mktemp /data/local/tmp/toolkit-shizuku.XXXXXX) || exit 1
            CLASSPATH=$apk nohup /system/bin/app_process -Djava.class.path=$apk -Dshizuku.library.path=$library ${vmArgs} \
                -Xcompiler-option --debuggable -Xcompiler-option --compiler-filter=speed \
                /system/bin --nice-name=toolkit_shizuku rikka.shizuku.server.ShizukuService \
                </dev/null >"${'$'}log" 2>&1 &
            pid=${'$'}!
            sleep 2
            if ! kill -0 "${'$'}pid" 2>/dev/null; then
                tail -n 4 "${'$'}log"
                rm -f "${'$'}log"
                exit 1
            fi
            rm -f "${'$'}log"
        """.trimIndent()
    }

    fun usbCommand(context: Context) = "adb shell " + quote(launchCommand(context))
    fun supportsWireless(context: Context) = android.os.Build.VERSION.SDK_INT >= 30 && adbBinary(context).canExecute()
    private fun adbBinary(context: Context) = File(context.applicationInfo.nativeLibraryDir, "libtoolkit_adb.so")

    fun reportStatus(message: String) { messages.value = message }

    internal suspend fun pair(context: Context, endpoint: LocalAdbEndpoint, code: String): Boolean = operation.withLock {
        messages.value = "Pairing with this phone"
        runOperation {
            require(endpoint.port in 1..65535 && code.length == 6 && code.all { it in '0'..'9' })
            val success = withContext(Dispatchers.IO) {
                try {
                    DirectWirelessAdb(context).use { it.pair(endpoint.address, endpoint.port, code) }
                } catch (_: Exception) {
                    false
                }
            }
            check(success) { "Pairing was interrupted. Keep the new Android pairing dialog open and reply with its current code." }
            messages.value = "Paired. Finding the wireless debugging service."
        }
    }

    suspend fun start(context: Context, mode: EmbeddedStart, port: Int? = null): Boolean = operation.withLock {
        if (isRunning) return@withLock true
        messages.value = "Starting Shizuku"
        runOperation {
            check(!Shizuku.pingBinder()) { "Stop the standalone Shizuku service before starting Toolkit’s service." }
            when (mode) {
                EmbeddedStart.ROOT -> execute(listOf("su", "-c", launchCommand(context)))
                EmbeddedStart.WIRELESS -> {
                    require(port != null && port in 1..65535) { "Turn on Wireless debugging first." }
                    messages.value = "Connecting to this phone’s wireless debugging service"
                    withContext(Dispatchers.IO) {
                        DirectWirelessAdb(context).use { connection ->
                            check(connection.connect("127.0.0.1", port)) { "Could not connect. Pair again to authorize Toolkit." }
                            connection.openStream("shell:${launchCommand(context)}").use { stream ->
                                stream.openInputStream().bufferedReader().use { it.readText() }.trim()
                            }
                        }
                    }
                }
                EmbeddedStart.LOCAL_ADB -> {
                    val address = "127.0.0.1:5555"
                    messages.value = "Connecting to this phone’s wireless debugging port"
                    val result = adb(context, "connect", address)
                    val connected = result.lineSequence().any { it.startsWith("connected to ") || it.startsWith("already connected to ") }
                    if (!connected && result.contains("authenticate", ignoreCase = true)) {
                        error("Approve Toolkit’s ADB fingerprint on this phone, then retry.")
                    }
                    check(connected) {
                        "No authorized local ADB listener on port 5555."
                    }
                    adb(context, "-s", address, "wait-for-device")
                    messages.value = "Connected. Starting the Shizuku service."
                    adb(context, "-s", address, "shell", launchCommand(context))
                }
                EmbeddedStart.USB -> error("Run the USB command from your computer.")
            }
            val connected = withTimeoutOrNull(15_000) { embeddedBinder.first { it?.isBinderAlive == true } }
            check(connected != null) { "Toolkit did not receive the Shizuku service connection." }
            preferences(context).edit().putBoolean("started", mode != EmbeddedStart.LOCAL_ADB).putString("mode", mode.name)
                .putInt("port", port ?: 0).apply()
            updateWatchdog(context)
        }
    }

    suspend fun recover(context: Context): Boolean {
        if (!wasEnabled(context) || isRunning) return true
        val prefs = preferences(context)
        val mode = EmbeddedStart.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: return false
        val savedPort = prefs.getInt("port", 0)
        val port = if (mode == EmbeddedStart.WIRELESS) {
            findLocalAdbPort(context, ADB_CONNECT_SERVICE, 5_000) ?: savedPort
        } else savedPort
        return start(context, mode, port)
    }

    suspend fun stop(context: Context) = operation.withLock {
        preferences(context).edit().putBoolean("started", false).apply()
        context.stopService(Intent(context, ShizukuWatchdog::class.java))
        if (isRunning && Shizuku.getBinder() === embeddedBinder.value) {
            runOperation { withContext(Dispatchers.IO) { Shizuku.exit() } }
        }
        if (!isRunning) messages.value = "Service stopped"
    }

    fun setWatchdog(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean("watchdog", enabled).apply()
        updateWatchdog(context)
    }

    fun setBoot(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean("boot", enabled).apply()
    }

    fun updateWatchdog(context: Context) {
        val intent = Intent(context, ShizukuWatchdog::class.java)
        if (watchdogEnabled(context) && wasEnabled(context)) {
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { messages.value = "Android blocked the watchdog from starting. Open the Shizuku tab and try again." }
        } else context.stopService(intent)
    }

    private suspend fun runOperation(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        messages.value = error.message ?: "Shizuku operation failed"
        false
    }

    private suspend fun adb(context: Context, vararg arguments: String, input: String? = null): String {
        check(supportsWireless(context)) { "This device needs Android 11 or newer and a compatible bundled ADB binary." }
        val directory = File(context.filesDir, "embedded-adb").apply { mkdirs() }
        return execute(
            listOf(adbBinary(context).absolutePath, "-L", "localfilesystem:${File(directory, "wireless.sock").absolutePath}") + arguments,
            mapOf(
                "HOME" to directory.absolutePath,
                "TMPDIR" to context.cacheDir.absolutePath,
                "ADB_LIBUSB" to "0",
                "ADB_MDNS" to "0",
                "ADB_MDNS_AUTO_CONNECT" to "0",
                "ADB_LOCAL_TRANSPORT_MAX_PORT" to "0"
            ),
            input
        )
    }

    private suspend fun execute(command: List<String>, environment: Map<String, String> = emptyMap(), input: String? = null): String =
        withContext(Dispatchers.IO) {
            val builder = ProcessBuilder(command).redirectErrorStream(true)
            builder.environment().putAll(environment)
            val process = builder.start()
            try {
                process.outputStream.bufferedWriter().use { if (input != null) it.appendLine(input) }
                check(process.waitFor(20, TimeUnit.SECONDS)) { "The start command timed out." }
                val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
                check(process.exitValue() == 0) { output.ifBlank { "The start command failed." } }
                output
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        }
}

class ShizukuWatchdog : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitoring = false
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(WATCHDOG_CHANNEL, "Shizuku watchdog", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(24, NotificationCompat.Builder(this, WATCHDOG_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle("Toolkit Shizuku watchdog")
            .setContentText("Checks the service you started in Toolkit")
            .setContentIntent(open)
            .setOngoing(true)
            .build())
        if (!monitoring) {
            monitoring = true
            scope.launch {
                var failures = 0
                while (isActive && EmbeddedShizuku.wasEnabled(this@ShizukuWatchdog)) {
                    if (failures > 0 || EmbeddedShizuku.isRunning) delay(30_000)
                    failures = if (EmbeddedShizuku.recover(this@ShizukuWatchdog)) 0 else failures + 1
                    if (!EmbeddedShizuku.watchdogEnabled(this@ShizukuWatchdog) || failures >= 3) break
                }
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

class ShizukuBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
            EmbeddedShizuku.bootEnabled(context) && EmbeddedShizuku.wasEnabled(context)
        ) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ShizukuWatchdog::class.java)) }
        }
    }
}
