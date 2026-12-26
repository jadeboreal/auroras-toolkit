package dev.aurora.toolkit.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.InputStream

data class CommandResult(val code: Int, val output: String) {
    val ok: Boolean get() = code == 0
}

enum class BackendKind(val label: String) {
    ROOT("Root"),
    SHIZUKU("Shizuku")
}

fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

interface Backend {
    val kind: BackendKind
    suspend fun run(command: String): CommandResult
    fun stream(command: String): Flow<String>
    suspend fun read(command: String, consume: (InputStream) -> Unit)
    suspend fun write(path: String, input: InputStream)
}

abstract class ProcessBackend : Backend {

    protected abstract fun spawn(command: String): Process

    private fun merged(command: String) = "( $command ) 2>&1"

    override suspend fun run(command: String): CommandResult = withContext(Dispatchers.IO) {
        val process = spawn(merged(command))
        try {
            val text = process.inputStream.bufferedReader().use { it.readText() }
            CommandResult(process.waitFor(), text.trimEnd())
        } finally {
            process.destroy()
        }
    }

    override fun stream(command: String): Flow<String> = callbackFlow {
        val process = withContext(Dispatchers.IO) { spawn(merged(command)) }
        val reader = launch(Dispatchers.IO) {
            process.inputStream.bufferedReader().use { output ->
                var line = output.readLine()
                while (line != null) {
                    send(line)
                    line = output.readLine()
                }
            }
            val status = process.waitFor()
            close(if (status == 0) null else IllegalStateException("Command exited with code $status"))
        }
        awaitClose {
            reader.cancel()
            process.destroy()
        }
    }

    override suspend fun write(path: String, input: InputStream) {
        withContext(Dispatchers.IO) {
            val process = spawn("cat > ${quote(path)} 2>/dev/null")
            try {
                process.outputStream.use { input.copyTo(it) }
                check(process.waitFor() == 0) { "Could not write the requested file" }
            } finally {
                process.destroy()
            }
        }
    }

    override suspend fun read(command: String, consume: (InputStream) -> Unit) = withContext(Dispatchers.IO) {
        coroutineScope {
            val process = spawn(command)
            // Closing the process also unblocks a read when an ADB transport stalls or is cancelled.
            val cleanup = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    process.destroy()
                }
            }
            try {
                process.inputStream.use(consume)
                check(process.waitFor() == 0) { "Could not read the requested file" }
            } finally {
                cleanup.cancel()
            }
        }
    }
}

object RootBackend : ProcessBackend() {
    override val kind = BackendKind.ROOT

    override fun spawn(command: String): Process =
        ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
}

object ShizukuBackend : ProcessBackend() {
    override val kind = BackendKind.SHIZUKU

    private val newProcess by lazy {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        ).apply { isAccessible = true }
    }

    override fun spawn(command: String): Process =
        newProcess.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
}
