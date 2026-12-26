package dev.aurora.toolkit.core

import android.content.Context
import android.os.Build
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private data class ToolPaths(val kind: BackendKind) {
    val dir = "/data/local/tmp/auroratoolkit-beta-${kind.name.lowercase()}"
    val home = "$dir/home"
    val staged = "$dir/staged"
    val bundled = "$dir/builtin-14"

    val guard = "[ ! -L $dir ] && [ \"\$(stat -c '%u:%a' $dir 2>/dev/null)\" = \"\$(id -u):700\" ]"
    private val socketKey = "$dir/adb-endpoint"
    fun prepare(socketId: String) =
        "umask 077; mkdir -m 700 $dir 2>/dev/null || true; $guard && " +
            "mkdir -p $home/.android $staged $bundled && " +
            "([ -s $socketKey ] || printf '%s' ${quote(socketId)} > $socketKey)"
    val env = "$guard || exit 1; export PATH=$dir:$bundled:\$PATH HOME=$home TMPDIR=$dir " +
        "ADB_LOCAL_TRANSPORT_MAX_PORT=0 ADB_SERVER_SOCKET=\"localabstract:aurora-\$(cat $socketKey)\";"
}

enum class Tool(val binary: String, val label: String, val purpose: String) {
    ODIN("odin4", "odin4", "Flashes Samsung firmware to phones in Download mode"),
    ADB("adb", "adb", "Talks to connected phones: install, reboot, shell"),
    FASTBOOT("fastboot", "fastboot", "For supported phones in bootloader mode")
}

enum class ToolSource(val label: String) { IMPORTED("Imported"), BUNDLED("Built in"), MISSING("Missing") }

class Toolbox private constructor(
    private val context: Context,
    private val provisioner: Provisioner,
    private val provider: () -> Backend?
) {
    constructor(context: Context, provider: () -> Backend?) : this(context, Provisioner(context), provider)

    fun kind(): BackendKind? = provider()?.kind

    private fun backend(): Backend = provider() ?: error("Grant root or Shizuku access first")

    suspend fun run(command: String): CommandResult {
        val selected = backend()
        return selected.run("${provisioner.prepare(selected).env} $command")
    }

    fun stream(command: String): Flow<String> = flow {
        val selected = backend()
        emitAll(selected.stream("${provisioner.prepare(selected).env} $command"))
    }

    suspend fun scanTools(): Map<Tool, ToolSource> {
        val selected = backend()
        val paths = provisioner.prepare(selected)
        val probes = Tool.entries.joinToString("; ") {
            "if [ -x ${paths.dir}/${it.binary} ]; then echo ${it.binary}:IMPORTED; " +
                "elif [ -x ${paths.bundled}/${it.binary} ]; then echo ${it.binary}:BUNDLED; fi"
        }
        val result = selected.run("${paths.env} $probes")
        check(result.ok) { result.output.ifBlank { "Could not check tools" } }
        val available = result.output.lineSequence().associate { it.substringBefore(':') to it.substringAfter(':') }
        return Tool.entries.associateWith { tool -> ToolSource.entries.firstOrNull { it.name == available[tool.binary] } ?: ToolSource.MISSING }
    }

    suspend fun executable(tool: Tool): Pair<ToolSource, String> {
        val selected = backend()
        val paths = provisioner.prepare(selected)
        val source = scanTools()[tool]
        return when (source) {
            ToolSource.IMPORTED -> source to "${paths.dir}/${tool.binary}"
            ToolSource.BUNDLED -> source to "${paths.bundled}/${tool.binary}"
            else -> error("${tool.label} is unavailable on this phone")
        }
    }

    internal fun pinned(): Toolbox {
        val selected = backend()
        return Toolbox(context, provisioner) { selected }
    }

    internal suspend fun writePrivate(path: String, input: InputStream) = backend().write(path, input)

    internal suspend fun readOutput(command: String, consume: (InputStream) -> Unit) {
        val selected = backend()
        selected.read("${provisioner.prepare(selected).env} ($command) 2>/dev/null", consume)
    }

    suspend fun installTool(tool: Tool, input: InputStream) {
        val selected = backend()
        val paths = provisioner.prepare(selected)
        writeAtomically(selected, "${paths.dir}/${tool.binary}", input, "700")
    }

    suspend fun removeTool(tool: Tool) {
        val selected = backend()
        val paths = provisioner.prepare(selected)
        val result = selected.run("${paths.env} rm -f ${paths.dir}/${tool.binary}")
        check(result.ok) { result.output.ifBlank { "Could not remove the imported tool" } }
    }

    suspend fun stage(input: InputStream, name: String): String {
        val selected = backend()
        val paths = provisioner.prepare(selected)
        val safe = name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(140)
        val path = "${paths.staged}/${UUID.randomUUID()}-$safe"
        writeAtomically(selected, path, input, "600")
        return path
    }

    private class Provisioner(context: Context) {
        private val assets = context.applicationContext.assets
        private val assetDirectory by lazy {
            Build.SUPPORTED_ABIS.asSequence().map { "native-tools/$it" }
                .firstOrNull { "adb" in assets.list(it).orEmpty() }
        }
        private val mutex = Mutex()
        private val prepared = mutableSetOf<BackendKind>()

        suspend fun prepare(backend: Backend): ToolPaths {
            val paths = ToolPaths(backend.kind)
            mutex.withLock {
                if (backend.kind in prepared) return paths
                val setup = backend.run(paths.prepare(UUID.randomUUID().toString()))
                check(setup.ok) { setup.output.ifBlank { "Could not open the private Toolkit tool directory" } }
                val directory = assetDirectory
                if (Build.VERSION.SDK_INT >= 30 && directory != null) {
                    for (file in assets.list(directory).orEmpty()) {
                        if (file !in listOf("adb", "fastboot", "odin4", "libusb-1.0.so")) continue
                        val destination = "${paths.bundled}/$file"
                        if (!backend.run("test -s $destination").ok) {
                            assets.open("$directory/$file").use {
                                writeAtomically(backend, destination, it, if (file.endsWith(".so")) "600" else "700")
                            }
                        }
                    }
                }
                prepared.add(backend.kind)
            }
            return paths
        }
    }
}

private suspend fun writeAtomically(backend: Backend, destination: String, input: InputStream, mode: String) {
    val temporary = "$destination.${UUID.randomUUID()}.tmp"
    try {
        backend.write(temporary, input)
        val result = backend.run("chmod $mode ${quote(temporary)} && mv -f ${quote(temporary)} ${quote(destination)}")
        check(result.ok) { result.output.ifBlank { "Could not set up the requested file" } }
    } finally {
        withContext(NonCancellable) { runCatching { backend.run("rm -f ${quote(temporary)}") } }
    }
}

object UriPaths {

    fun resolve(uri: Uri): String? {
        if (uri.authority != "com.android.externalstorage.documents") return null
        val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val parts = id.split(":", limit = 2)
        if (parts.size != 2) return null
        val base = if (parts[0].equals("primary", ignoreCase = true)) {
            "/storage/emulated/0"
        } else {
            "/storage/${parts[0]}"
        }
        return "$base/${parts[1]}"
    }

    fun displayName(context: Context, uri: Uri): String =
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: uri.lastPathSegment
            ?: "file"
}

class Stager(private val context: Context, private val toolbox: Toolbox) {

    suspend fun pathFor(uri: Uri, onStage: (String) -> Unit): String {
        UriPaths.resolve(uri)?.let { return it }
        val name = UriPaths.displayName(context, uri)
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open $name")
        return input.use { toolbox.stage(it, name) }.also(onStage)
    }
}
