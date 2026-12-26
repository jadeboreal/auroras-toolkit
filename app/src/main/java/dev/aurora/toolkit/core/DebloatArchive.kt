package dev.aurora.toolkit.core

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Recovery APKs for personal apps and records of data retained by Android on the phone. */
internal class DebloatArchive(private val context: Context) {
    private val root = File(context.noBackupFilesDir, "debloat-recovery")

    suspend fun scope(shell: Toolbox, target: Target, userId: Int): File {
        val device = if (target.isLocal) "local" else {
            val id = shell.run(target.shell("settings --user $userId get secure android_id"))
                .output.trim().takeIf { it.matches(Regex("[0-9a-fA-F]{16}")) }
            "connected-${id ?: target.serial}"
        }
        val key = Base64.encodeToString(device.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return File(root, "$key-$userId")
    }

    fun labels(scope: File): Map<String, String> = scope.listFiles().orEmpty().mapNotNull { entry ->
        val label = File(entry, "label")
        if (packageName.matches(entry.name) && label.isFile && apks(scope, entry.name).isNotEmpty()) {
            entry.name to runCatching { label.readText() }.getOrDefault(entry.name)
        } else null
    }.toMap()

    suspend fun save(shell: Toolbox, target: Target, userId: Int, scope: File, name: String, label: String) {
        val output = shell.run(target.shell("pm path --user $userId ${quote(name)}"))
        check(output.ok) { output.output.ifBlank { "Could not find the installed APKs." } }
        val paths = output.output.lineSequence().filter { it.startsWith("package:/") }
            .map { it.removePrefix("package:").trim() }.toList()
        check(paths.isNotEmpty()) { "Android did not return an installed APK path." }
        check(scope.isDirectory || scope.mkdirs()) { "Could not open Toolkit's app recovery storage." }
        val pending = Files.createTempDirectory(scope.toPath(), ".pending-").toFile()
        try {
            var remaining = 4L * 1024 * 1024 * 1024
            for ((index, path) in paths.withIndex()) {
                val apk = File(pending, "part-${index.toString().padStart(4, '0')}.apk")
                val checksum = shell.run(target.shell("sha256sum ${quote(path)}"))
                val expected = checksum.output.trim().substringBefore(' ').lowercase()
                check(checksum.ok && expected.matches(Regex("[0-9a-f]{64}"))) {
                    "Could not verify the installed APK before removal."
                }
                val digest = MessageDigest.getInstance("SHA-256")
                val readApk = "cat ${quote(path)}"
                val readCommand = if (target.isLocal) readApk else {
                    "adb -s ${quote(requireNotNull(target.serial))} exec-out ${quote(readApk)}"
                }
                shell.readOutput(readCommand) { input ->
                    apk.outputStream().buffered().use { file ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            remaining -= count
                            check(remaining >= 0) { "The recovery APKs exceed the 4 GB limit." }
                            digest.update(buffer, 0, count)
                            file.write(buffer, 0, count)
                        }
                    }
                }
                check(digest.digest().joinToString("") { "%02x".format(it) } == expected) {
                    "The saved APK did not match the installed APK. The app was left installed."
                }
                ZipFile(apk).use {
                    check(it.getEntry("AndroidManifest.xml") != null) { "Could not save a valid recovery APK." }
                }
            }
            File(pending, "label").writeText(label)
            val destination = directory(scope, name)
            check(destination.deleteRecursively() && pending.renameTo(destination)) { "Could not save the app for recovery." }
        } finally {
            pending.deleteRecursively()
        }
    }

    fun remove(scope: File, name: String) {
        directory(scope, name).deleteRecursively()
    }

    fun recordKeepData(scope: File, name: String) {
        val entry = directory(scope, name)
        check(entry.isDirectory || entry.mkdirs()) { "Could not open Toolkit's app recovery storage." }
        val marker = File(entry, "keep-data")
        check(marker.isFile || marker.createNewFile()) { "Could not record app data retention for recovery." }
    }

    fun requestedKeepData(scope: File, name: String): Boolean =
        File(directory(scope, name), "keep-data").isFile

    fun icon(scope: File, name: String, size: Int): Bitmap? {
        val files = apks(scope, name)
        val base = files.firstOrNull() ?: return null
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(base.path, 0)?.applicationInfo ?: return null
        info.sourceDir = base.path
        info.publicSourceDir = base.path
        val splits = files.drop(1).map { it.path }.toTypedArray()
        info.splitSourceDirs = splits
        info.splitPublicSourceDirs = splits
        return info.loadIcon(pm).toBitmap(size, size)
    }

    suspend fun restore(shell: Toolbox, target: Target, userId: Int, scope: File, name: String): String {
        val existing = shell.run(target.shell("cmd package install-existing --user $userId ${quote(name)}"))
        if (existing.ok && existing.output.contains("installed for user")) return existing.output
        val files = apks(scope, name)
        check(files.isNotEmpty()) { existing.output.ifBlank { "There is no saved APK for this app." } }
        val staged = mutableListOf<String>()
        try {
            for (file in files) staged += file.inputStream().use { shell.stage(it, file.name) }
            if (!target.isLocal) {
                val install = if (files.size == 1) "install" else "install-multiple"
                val paths = staged.joinToString(" ", transform = ::quote)
                return shell.checked("adb -s ${quote(requireNotNull(target.serial))} $install -r --user $userId $paths")
            }
            val reply = shell.checked("pm install-create -r --user $userId -S ${files.sumOf(File::length)}")
            val session = Regex("\\[(\\d+)]").find(reply)?.groupValues?.get(1)
                ?: error("Android did not supply an installation session.")
            try {
                for ((index, path) in staged.withIndex()) {
                    shell.checked("pm install-write -S ${files[index].length()} $session part-$index.apk ${quote(path)}")
                }
                return shell.checked("pm install-commit $session")
            } finally {
                withContext(NonCancellable) { runCatching { shell.run("pm install-abandon $session") } }
            }
        } finally {
            if (staged.isNotEmpty()) withContext(NonCancellable) {
                runCatching { shell.run("rm -f -- ${staged.joinToString(" ", transform = ::quote)}") }
            }
        }
    }

    private suspend fun Toolbox.checked(command: String): String {
        val result = run(command)
        check(result.ok && !result.output.trimStart().startsWith("Failure")) {
            result.output.ifBlank { "Android's installer failed (${result.code})." }
        }
        return result.output.ifBlank { "Installation completed." }
    }

    private fun directory(scope: File, name: String): File {
        require(packageName.matches(name))
        return File(scope, name)
    }

    private fun apks(scope: File, name: String): List<File> =
        directory(scope, name).listFiles().orEmpty().filter { it.isFile && it.extension == "apk" }.sortedBy(File::getName)

    private companion object {
        val packageName = Regex("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)*")
    }
}
