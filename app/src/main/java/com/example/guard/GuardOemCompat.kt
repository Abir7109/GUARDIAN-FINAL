package com.example.guard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

object GuardOemCompat {
    fun displayName(): String {
        val name = Build.MANUFACTURER
            .takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
            ?: Build.BRAND
        return name
            .takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
            ?.replaceFirstChar { it.uppercase() }
            ?: "Android"
    }

    fun autostartIntents(): List<Intent> =
        autostartIntentsFor(Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty())

    internal fun autostartIntentsFor(manufacturer: String, brand: String): List<Intent> {
        return when {
            manufacturer.matchesAny("xiaomi", "redmi", "poco") ||
                brand.matchesAny("xiaomi", "redmi", "poco") -> listOf(
                component(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity",
                ),
                component(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartActivity",
                ),
            )

            manufacturer.matchesAny("oppo", "realme") || brand.matchesAny("oppo", "realme") -> listOf(
                component(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                ),
                component(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.startupapp.StartupAppListActivity",
                ),
                component(
                    "com.oppo.safe",
                    "com.oppo.safe.permission.startup.StartupAppListActivity",
                ),
            )

            manufacturer.matchesAny("vivo", "iqoo") || brand.matchesAny("vivo", "iqoo") -> listOf(
                component(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                ),
                component(
                    "com.iqoo.secure",
                    "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                ),
            )

            manufacturer.matchesAny("huawei", "honor") || brand.matchesAny("huawei", "honor") -> listOf(
                component(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
                component(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.optimize.process.ProtectActivity",
                ),
            )

            manufacturer.matchesAny("oneplus") || brand.matchesAny("oneplus") -> listOf(
                component(
                    "com.oneplus.security",
                    "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
                ),
            )

            manufacturer.matchesAny("asus") || brand.matchesAny("asus") -> listOf(
                component(
                    "com.asus.mobilemanager",
                    "com.asus.mobilemanager.autostart.AutoStartActivity",
                ),
            )

            manufacturer.matchesAny("samsung") || brand.matchesAny("samsung") -> listOf(
                component(
                    "com.samsung.android.lool",
                    "com.samsung.android.sm.battery.ui.BatteryActivity",
                ),
                Intent("com.samsung.android.sm.ACTION_BATTERY")
                    .setPackage("com.samsung.android.lool"),
            )

            else -> emptyList()
        }
    }

    fun openAutostartSettings(context: Context): Boolean {
        for (intent in autostartIntents()) {
            if (context.tryStart(intent)) return true
        }
        return context.tryStart(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:${context.packageName}"),
            ),
        )
    }

    fun guidance(bn: Boolean): String = if (bn) {
        "${displayName()} ফোনে ব্যাকগ্রাউন্ডে নির্ভরযোগ্যভাবে চালাতে Autostart/Startup-এ Guardian-কে অনুমতি দিন, " +
            "Battery usage-কে Unrestricted করুন এবং ব্যাটারি অপ্টিমাইজেশন বন্ধ করুন।"
    } else {
        "On ${displayName()}, allow Guardian in Autostart/Startup, set Battery usage to Unrestricted, " +
            "and disable battery optimisation so alerts survive the screen being off."
    }

    private fun component(packageName: String, className: String): Intent =
        Intent().setComponent(ComponentName(packageName, className))

    private fun String.matchesAny(vararg values: String): Boolean =
        values.any { equals(it, ignoreCase = true) }

    private fun Context.tryStart(intent: Intent): Boolean = try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }
}
