package com.example.guard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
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
                component(
                    "com.oplus.safecenter",
                    "com.oplus.safecenter.permission.startup.StartupAppListActivity",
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

            manufacturer.matchesAny("huawei") || brand.matchesAny("huawei") -> listOf(
                component(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
                component(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.optimize.process.ProtectActivity",
                ),
                component(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
            )

            manufacturer.matchesAny("honor") || brand.matchesAny("honor") -> listOf(
                component(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
                component(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.optimize.process.ProtectActivity",
                ),
                component(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
            )

            manufacturer.matchesAny("transsion", "infinix", "tecno", "itel") ||
                brand.matchesAny("transsion", "infinix", "tecno", "itel") -> listOf(
                component(
                    "com.transsion.phonemaster",
                    "com.transsion.phonemaster.ui.activity.PowerSavingActivity",
                ),
                component(
                    "com.transsion.phonemaster",
                    "com.transsion.phonemaster.ui.activity.AppsPermissionActivity",
                ),
            )

            manufacturer.matchesAny("meizu") || brand.matchesAny("meizu") -> listOf(
                component(
                    "com.meizu.safe",
                    "com.meizu.safe.permission.SmartBGActivity",
                ),
            )

            manufacturer.matchesAny("letv") || brand.matchesAny("letv") -> listOf(
                component(
                    "com.letv.android.letvsafe",
                    "com.letv.android.letvsafe.AutobootManageActivity",
                ),
            )

            manufacturer.matchesAny("oneplus") || brand.matchesAny("oneplus") -> listOf(
                component(
                    "com.oneplus.security",
                    "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
                ),
                component(
                    "com.oplus.safecenter",
                    "com.oplus.safecenter.permission.startup.StartupAppListActivity",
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
        if (
            context.tryStart(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        ) {
            return true
        }
        if (context.tryStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
            return true
        }
        return context.tryStart(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ),
        )
    }

    fun settingsButtonLabel(bn: Boolean): String {
        val samsung = Build.MANUFACTURER.matchesAny("samsung") || Build.BRAND.matchesAny("samsung")
        return when {
            samsung && bn -> "Samsung ব্যাটারি সেটিংস খুলুন"
            samsung -> "Open Samsung battery settings"
            autostartIntents().isNotEmpty() && bn -> "ব্র্যান্ড সেটিংস খুলুন"
            autostartIntents().isNotEmpty() -> "Open brand settings"
            bn -> "ব্যাটারি সেটিংস খুলুন"
            else -> "Open battery settings"
        }
    }

    fun guidance(bn: Boolean): String {
        val vendorSpecific = autostartIntents().isNotEmpty()
        val samsung = Build.MANUFACTURER.matchesAny("samsung") || Build.BRAND.matchesAny("samsung")
        if (bn) {
            return when {
                samsung ->
                    "Samsung-এ Settings → Battery → Background usage limits খুলে Guardian AI-কে " +
                        "Never sleeping apps-এ যোগ করুন, তারপর App info → Battery → Unrestricted করুন।"
                vendorSpecific ->
                    "${displayName()} ফোনে ব্যাকগ্রাউন্ডে নির্ভরযোগ্যভাবে চালাতে Autostart/Startup-এ Guardian-কে অনুমতি দিন, " +
                        "Battery usage-কে Unrestricted করুন এবং ব্যাটারি অপ্টিমাইজেশন বন্ধ করুন।"
                else ->
                    "${displayName()} ফোনে স্ট্যান্ডার্ড Android ব্যাটারি নিয়ন্ত্রণ ব্যবহার হয়। " +
                        "Settings → Apps → Guardian AI → Battery থেকে Battery usage-কে Unrestricted করুন " +
                        "এবং ব্যাটারি অপ্টিমাইজেশন বন্ধ করুন।"
            }
        }
        return when {
            samsung ->
                "On Samsung, open Settings → Battery → Background usage limits and add Guardian AI to " +
                    "Never sleeping apps, then set App info → Battery → Unrestricted."
            vendorSpecific ->
                "On ${displayName()}, allow Guardian in Autostart/Startup, set Battery usage to Unrestricted, " +
                    "and disable battery optimisation so alerts survive the screen being off."
            else ->
                "${displayName()} uses standard Android battery controls. Open Settings → Apps → Guardian AI → Battery, " +
                    "set Battery usage to Unrestricted, and disable battery optimisation so alerts survive the screen being off."
        }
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
