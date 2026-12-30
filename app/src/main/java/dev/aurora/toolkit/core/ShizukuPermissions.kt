package dev.aurora.toolkit.core

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Bundle
import android.os.Parcel
import android.view.WindowManager
import rikka.parcelablelist.ParcelableListSlice
import rikka.shizuku.server.ServerConstants

internal object ShizukuPermissions {
    private const val DESCRIPTOR = "moe.shizuku.server.IShizukuService"

    private fun <T> call(
        code: Int,
        write: (Parcel) -> Unit = {},
        read: (Parcel) -> T
    ): T {
        val binder = checkNotNull(EmbeddedShizuku.binder.value) { "Built-in Shizuku is stopped." }
        val args = Parcel.obtain()
        val result = Parcel.obtain()
        try {
            args.writeInterfaceToken(DESCRIPTOR)
            write(args)
            check(binder.transact(code, args, result, 0)) { "Restart built-in Shizuku to update permission management." }
            result.readException()
            return read(result)
        } finally {
            args.recycle()
            result.recycle()
        }
    }

    fun prompt(token: String, decision: Int): ApplicationInfo? =
        call(ServerConstants.BINDER_TRANSACTION_permissionPrompt, {
            it.writeString(token)
            it.writeInt(decision)
        }) { it.readTypedObject(ApplicationInfo.CREATOR) }

    fun allowedApps(): List<PackageInfo> =
        call(ServerConstants.BINDER_TRANSACTION_getAllowedApplications) { parcel ->
            ParcelableListSlice.CREATOR.createFromParcel(parcel).list.filterIsInstance<PackageInfo>()
        }

    fun revoke(uid: Int): Boolean =
        call(ServerConstants.BINDER_TRANSACTION_revokeApplication, { it.writeInt(uid) }) { it.readInt() == 1 }
}

class ShizukuPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val token = intent.getStringExtra(ServerConstants.EXTRA_PERMISSION_TOKEN)
        val app = token?.let { runCatching { ShizukuPermissions.prompt(it, ServerConstants.PROMPT_READ) }.getOrNull() }
        if (app == null) {
            finish()
            return
        }
        val requestToken = checkNotNull(token)
        fun answer(decision: Int) {
            runCatching { ShizukuPermissions.prompt(requestToken, decision) }
            finish()
        }
        val label = app.loadLabel(packageManager).toString().lineSequence().first()
            .filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
            .trim().take(100).ifBlank { app.packageName }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Allow Shizuku access?")
            .setMessage("$label\n${app.packageName}\n\nThis app is asking to run actions with built-in Shizuku privileges.")
            .setPositiveButton("Always allow") { _, _ -> answer(ServerConstants.PROMPT_ALWAYS_ALLOW) }
            .setNeutralButton("Allow once") { _, _ -> answer(ServerConstants.PROMPT_ALLOW_ONCE) }
            .setNegativeButton("Deny") { _, _ -> answer(ServerConstants.PROMPT_DENY) }
            .setOnCancelListener { answer(ServerConstants.PROMPT_DENY) }
            .create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).filterTouchesWhenObscured = true
    }
}
