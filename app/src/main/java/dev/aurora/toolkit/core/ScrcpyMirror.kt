package dev.aurora.toolkit.core

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

enum class MirrorQuality(val label: String, val maxSize: Int, val bitRate: Int) {
    DATA_SAVER("Data saver", 640, 1_200_000),
    BALANCED("Balanced", 1024, 3_000_000),
    SHARP("Sharp", 1600, 6_000_000)
}

internal class ScrcpyMirror(private val context: Context, private val toolbox: Toolbox) {
    suspend fun play(target: Target, quality: MirrorQuality, surface: Surface, onSize: (Int, Int) -> Unit) =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val serial = target.serial ?: error("Select a connected Android phone")
                val host = toolbox.pinned()
                val adb = "adb -s ${quote(serial)}"
                val sessionId = String.format(Locale.ROOT, "%08x", Random.nextInt(1, Int.MAX_VALUE))
                val deviceJar = "/data/local/tmp/aurora-scrcpy-$sessionId.jar"
                val directory = host.run("mktemp -d /data/local/tmp/aurora-mirror.XXXXXXXX").requireOutput()
                check(directory.matches(Regex("/data/local/tmp/aurora-mirror\\.[A-Za-z0-9]+"))) {
                    "Could not prepare the scrcpy server"
                }
                var port: Int? = null
                var server: Job? = null
                val serverMessage = AtomicReference<String>()
                try {
                    val localJar = "$directory/server.jar"
                    context.assets.open("scrcpy/server.jar").use { host.writePrivate(localJar, it) }
                    host.run("$adb push ${quote(localJar)} ${quote(deviceJar)}").requireOutput()
                    port = host.run("$adb forward tcp:0 localabstract:scrcpy_$sessionId")
                        .requireOutput().toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: error("ADB did not return a forwarding port")
                    val remote = "CLASSPATH=$deviceJar app_process / com.genymobile.scrcpy.Server 5.0.1 " +
                        "scid=$sessionId tunnel_forward=true audio=false control=false cleanup=false " +
                        "send_device_meta=false video_codec=h264 max_size=${quality.maxSize} " +
                        "video_bit_rate=${quality.bitRate} max_fps=30"
                    server = launch {
                        host.stream("$adb shell ${quote(remote)}").collect { serverMessage.set(it) }
                    }

                    connect(port, server, serverMessage).use { socket ->
                        val input = DataInputStream(BufferedInputStream(
                            CancellableInput(socket, coroutineContext.job)
                        ))
                        decode(input, surface, onSize)
                    }
                } finally {
                    server?.cancel()
                    withContext(NonCancellable) {
                        port?.let { runCatching { host.run("$adb forward --remove tcp:$it") } }
                        runCatching { host.run("$adb shell rm -f ${quote(deviceJar)}") }
                        runCatching { host.run("rm -f ${quote("$directory/server.jar")}; rmdir ${quote(directory)}") }
                    }
                }
            }
        }

    private suspend fun connect(port: Int, server: Job, message: AtomicReference<String>): Socket {
        val deadline = android.os.SystemClock.elapsedRealtime() + 10_000
        while (server.isActive && android.os.SystemClock.elapsedRealtime() < deadline) {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress("127.0.0.1", port), 400)
                socket.soTimeout = 600
                if (socket.getInputStream().read() == 0) return socket
            } catch (_: IOException) {
                // ADB can accept the local connection before scrcpy starts listening on the phone.
            }
            socket.close()
            delay(100)
        }
        throw IOException(message.get()?.take(200) ?: "Timed out waiting for the connected phone")
    }

    private suspend fun decode(input: DataInputStream, surface: Surface, onSize: (Int, Int) -> Unit) {
        check(input.readInt() == 0x68323634) { "The phone could not start its H.264 encoder" }
        var decoder: MediaCodec? = null
        val info = MediaCodec.BufferInfo()
        var data = ByteArray(0)
        try {
            while (true) {
                val packet = ScrcpyPacket.readHeader(input)
                when (packet) {
                    is ScrcpyPacket.Session -> {
                        val previous = decoder
                        decoder = null
                        previous?.dispose()
                        withContext(Dispatchers.Main) { onSize(packet.width, packet.height) }
                        val next = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                        decoder = next
                        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, packet.width, packet.height)
                        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, ScrcpyPacket.MAX_FRAME_BYTES)
                        next.configure(format, surface, null, 0)
                        next.start()
                    }
                    is ScrcpyPacket.Frame -> {
                        val codec = checkNotNull(decoder) { "Missing scrcpy video dimensions" }
                        if (data.size < packet.length) data = ByteArray(packet.length)
                        input.readFully(data, 0, packet.length)
                        val deadline = android.os.SystemClock.elapsedRealtime() + 3_000
                        var slot = codec.dequeueInputBuffer(10_000)
                        while (slot < 0 && android.os.SystemClock.elapsedRealtime() < deadline) {
                            drain(codec, info, 0)
                            slot = codec.dequeueInputBuffer(10_000)
                        }
                        check(slot >= 0) { "The H.264 decoder stopped responding" }
                        val buffer = checkNotNull(codec.getInputBuffer(slot))
                        buffer.clear()
                        check(buffer.remaining() >= packet.length) { "The H.264 packet is larger than the decoder buffer" }
                        buffer.put(data, 0, packet.length)
                        val flags = if (packet.config) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0
                        codec.queueInputBuffer(slot, 0, packet.length, packet.pts, flags)
                        drain(codec, info, if (packet.config) 0 else 15_000)
                    }
                }
            }
        } finally {
            decoder?.dispose()
        }
    }

    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo, timeout: Long) {
        var pending = codec.dequeueOutputBuffer(info, timeout)
        while (pending != MediaCodec.INFO_TRY_AGAIN_LATER) {
            if (pending >= 0) codec.releaseOutputBuffer(pending, info.size > 0)
            pending = codec.dequeueOutputBuffer(info, 0)
        }
    }

    private fun MediaCodec.dispose() {
        runCatching { stop() }
        runCatching { release() }
    }

    private fun CommandResult.requireOutput(): String {
        if (!ok) throw IOException(output.ifBlank { "ADB command failed (exit $code)" })
        return output.trim()
    }

    private class CancellableInput(socket: Socket, private val job: Job) : FilterInputStream(socket.getInputStream()) {
        override fun read(): Int = retry { super.read() }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            retry { super.read(buffer, offset, length) }

        private inline fun retry(action: () -> Int): Int {
            while (true) {
                job.ensureActive()
                try {
                    return action()
                } catch (_: SocketTimeoutException) {
                    // A still screen can be idle indefinitely. Recheck cancellation between reads.
                }
            }
        }
    }
}
