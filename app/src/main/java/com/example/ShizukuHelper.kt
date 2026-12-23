package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import rikka.shizuku.Shizuku

/** Shizuku gives shell (ADB) level access, not real root. It is enough to grant our permissions. */
object ShizukuHelper {
    const val REQUEST = 7001

    fun running() = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun granted() = running() && runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    private fun shell(cmd: String): Boolean = runCatching {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        val process = m.invoke(null, arrayOf("sh", "-c", "$cmd >/dev/null 2>&1"), null, null) as Process
        process.waitFor() == 0
    }.getOrDefault(false)

    /** Call off the main thread. Returns true when the essential steps worked. */
    fun applyAll(context: Context): Boolean {
        val pkg = context.packageName
        val secure = shell("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")
        val overlay = shell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        // Optional steps: not available on every Android version
        shell("appops set $pkg ACCESS_RESTRICTED_SETTINGS allow")
        shell("dumpsys deviceidle whitelist +$pkg")
        shell("cmd appops set $pkg RUN_IN_BACKGROUND allow")
        shell("cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow")
        shell("am set-standby-bucket $pkg active")
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        ensureAccessibility(context)
        return secure && overlay
    }

    /** Turns our accessibility service back on if the system switched it off. */
    fun ensureAccessibility(context: Context) {
        val prefs = context.getSharedPreferences("shizuku_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enabled", false)) return
        if (context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") !=
            PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            val resolver = context.contentResolver
            val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            val me = ComponentName(context, LensAccessibilityService::class.java)
            val list = Settings.Secure.getString(resolver, key).orEmpty().split(':').filter { it.isNotBlank() }
            if (list.none { ComponentName.unflattenFromString(it) == me }) {
                Settings.Secure.putString(resolver, key, (list + me.flattenToString()).joinToString(":"))
            }
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        }
    }
}
