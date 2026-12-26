package dev.aurora.toolkit.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.util.UUID

internal class RemoteAppIcons(private val context: Context, private val toolbox: Toolbox) {
    fun load(target: Target, userId: Int, packages: List<String>, size: Int): Flow<Pair<String, Bitmap>> = flow {
        val serial = requireNotNull(target.serial)
        val shell = toolbox.pinned()
        val deviceJar = "/data/local/tmp/aurora-icons-${UUID.randomUUID()}.jar"
        val adb = "adb -s ${quote(serial)}"
        val localJar = context.assets.open("remote-icons.jar").use { shell.stage(it, "remote-icons.jar") }
        try {
            val push = shell.run("$adb push ${quote(localJar)} ${quote(deviceJar)}")
            check(push.ok) { push.output.ifBlank { "Could not send the icon reader to the connected phone." } }
            val setup = shell.run(target.shell("chmod 444 ${quote(deviceJar)}"))
            check(setup.ok) { setup.output.ifBlank { "Could not prepare the connected phone's icon reader." } }
            for (batch in packages.chunked(64)) {
                val names = batch.joinToString(" ", transform = ::quote)
                val requested = batch.toHashSet()
                val reader = "CLASSPATH=${quote(deviceJar)} app_process /system/bin " +
                    "dev.aurora.toolkit.remote.PackageIcons $userId ${size.coerceIn(24, 144)} $names"
                shell.stream(target.shell(reader)).collect { line ->
                    if (!line.startsWith("icon:")) return@collect
                    val name = line.substringAfter(':').substringBefore(':')
                    val encoded = line.substringAfter("icon:$name:", "")
                    if (name !in requested || encoded.isEmpty() || encoded.length > 128_000) return@collect
                    val bytes = try {
                        Base64.decode(encoded, Base64.DEFAULT)
                    } catch (_: IllegalArgumentException) {
                        return@collect
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { emit(name to it) }
                }
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { shell.run(target.shell("rm -f ${quote(deviceJar)}")) }
                runCatching { shell.run("rm -f ${quote(localJar)}") }
            }
        }
    }.flowOn(Dispatchers.IO)
}
