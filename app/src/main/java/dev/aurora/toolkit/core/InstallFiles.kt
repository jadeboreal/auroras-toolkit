package dev.aurora.toolkit.core

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile

internal object InstallFiles {
    private const val maxBytes = 1024L * 1024 * 1024
    private val archives = setOf("apkm", "apks", "xapk", "zip")

    fun isArchive(name: String): Boolean = extension(name) in archives

    private fun extension(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun prepare(name: String, input: InputStream, directory: File): List<File> {
        val kind = extension(name)
        require(kind == "apk" || kind == "atk" || kind in archives) {
            "Choose an APK, ATK, APKM, APKS, XAPK, or ZIP containing APKs."
        }
        val file = File(directory, if (isArchive(name)) "bundle.zip" else "package.apk")
        copyLimited(input, file, maxBytes)
        if (!isArchive(name)) {
            validateApk(file)
            return listOf(file)
        }

        return ZipFile(file).use { zip ->
            check(zip.size() <= 2048) { "Too many entries in this package bundle." }
            val entries = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
            check(entries.none { extension(it.name) == "obb" }) {
                "This bundle contains OBB game data. Choose an APK-only export."
            }
            val apks = entries.filter { extension(it.name) == "apk" && !it.name.startsWith("__MACOSX/") }
            check(apks.size in 1..128) { "This bundle must contain 1–128 APKs." }
            // A bundletool archive can contain several alternative base APKs for different devices.
            val baseCount = apks.count {
                val filename = it.name.substringAfterLast('/').lowercase(Locale.ROOT)
                filename in setOf("base.apk", "base-master.apk") || it.name.startsWith("standalones/")
            }
            check(baseCount <= 1 && (entries.none { it.name == "toc.pb" } || baseCount == 1)) {
                "This archive has multiple variants. Export a device-specific APK set."
            }
            check(apks.all { it.size in 1..maxBytes } && apks.sumOf { it.size } <= maxBytes) {
                "The uncompressed APKs exceed 1 GB or have invalid sizes."
            }
            apks.mapIndexed { index, entry ->
                val apk = File(directory, "split-$index.apk")
                zip.getInputStream(entry).use { copyLimited(it, apk, entry.size) }
                validateApk(apk)
                apk
            }
        }.also { file.delete() }
    }

    private fun validateApk(file: File) {
        ZipFile(file).use { check(it.getEntry("AndroidManifest.xml") != null) { "An entry is not an Android APK." } }
    }

    private fun copyLimited(input: InputStream, target: File, limit: Long) {
        target.outputStream().buffered().use { output ->
            val buffer = ByteArray(64 * 1024)
            var remaining = limit
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                remaining -= count
                check(remaining >= 0) { "The package exceeds its size limit." }
                output.write(buffer, 0, count)
            }
        }
    }

    fun submit(context: Context, files: List<File>) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(files.sumOf { it.length() })
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        var submitted = false
        try {
            installer.openSession(id).use { session ->
                files.forEachIndexed { index, file ->
                    session.openWrite("package-$index.apk", 0, file.length()).use { output ->
                        file.inputStream().use { it.copyTo(output) }
                        session.fsync(output)
                    }
                }
                val callback = Intent(context, InstallResultActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val options = if (Build.VERSION.SDK_INT >= 35) {
                    ActivityOptions.makeBasic().apply {
                        pendingIntentCreatorBackgroundActivityStartMode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }.toBundle()
                } else null
                val status = PendingIntent.getActivity(context, id, callback, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_CANCEL_CURRENT, options)
                session.commit(status.intentSender)
                submitted = true
            }
        } finally {
            if (!submitted) runCatching { installer.abandonSession(id) }
        }
    }
}

class InstallResultActivity : Activity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                try {
                    checkNotNull(confirmation)
                    startActivity(confirmation)
                } catch (_: Exception) {
                    val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
                    if (session >= 0) runCatching { packageManager.packageInstaller.abandonSession(session) }
                    Toast.makeText(this, "Could not open Android’s install confirmation.", Toast.LENGTH_LONG).show()
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Toast.makeText(this, "App installed.", Toast.LENGTH_SHORT).show()
            else -> {
                val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Toast.makeText(this, detail ?: "Android did not install the app.", Toast.LENGTH_LONG).show()
            }
        }
        finish()
    }
}
