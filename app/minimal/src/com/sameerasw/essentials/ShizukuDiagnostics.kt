package com.sameerasw.essentials

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** Optional, read-only binder status; permission is requested only from the button. */
class ShizukuDiagnostics(private val refresh: () -> Unit) {
    private val received = Shizuku.OnBinderReceivedListener { refresh() }
    private val dead = Shizuku.OnBinderDeadListener { refresh() }
    private val permission = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    fun register() {
        Shizuku.addBinderReceivedListener(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
    }
    fun unregister() {
        Shizuku.removeBinderReceivedListener(received)
        Shizuku.removeBinderDeadListener(dead)
        Shizuku.removeRequestPermissionResultListener(permission)
    }
    fun status(): String = try {
        if (!Shizuku.pingBinder()) "Shizuku: binder unavailable"
        else if (Shizuku.isPreV11()) "Shizuku: pre-v11 unsupported"
        else {
            val granted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            if (!granted) "Shizuku: connected; permission not granted"
            else {
                val uid = Shizuku.getUid()
                "Shizuku: permission granted; UID $uid (" + when (uid) {
                    2000 -> "shell / ADB, not root"
                    0 -> "root"
                    else -> "other identity"
                } + ")"
            }
        }
    } catch (e: Exception) { "Shizuku: unavailable (${e.javaClass.simpleName})" }

    fun request(): String? = try {
        when {
            !Shizuku.pingBinder() -> "Shizuku binder unavailable"
            Shizuku.isPreV11() -> "Shizuku pre-v11 is unsupported"
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> "Shizuku permission already granted"
            Shizuku.shouldShowRequestPermissionRationale() -> "Permission denied; change it in Shizuku"
            else -> { Shizuku.requestPermission(1042); null }
        }
    } catch (e: Exception) { "Shizuku request failed: ${e.javaClass.simpleName}" }
}
