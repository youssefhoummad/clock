package com.yousser.clock.alarm

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.yousser.clock.R

/**
 * What the phone must allow before an alarm can ring in its time, read from the live state every
 * time the app comes to the front.
 *
 * Nothing here is remembered. A permission can be taken away hours after it was given — MIUI does
 * exactly that, on its own schedule — so the only useful answer is the one the phone gives now.
 */
enum class HealthItem { FULL_SCREEN, NOTIFICATIONS, BATTERY, OVERLAY }

object Health {
    /** Android 14 and later: the member (or MIUI) can withdraw the full-screen alarm at any time. */
    fun fullScreen(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 34 ||
            (ctx.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true)

    fun notifications(ctx: Context): Boolean =
        NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /** True when the phone may not put the app to sleep, which is what makes an alarm late. */
    fun battery(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

    fun overlay(ctx: Context): Boolean = RingLauncher.canOpenOverApps(ctx)

    /** What is missing right now, the item that hurts the alarm most first. */
    fun missing(ctx: Context): List<HealthItem> = buildList {
        if (!fullScreen(ctx)) add(HealthItem.FULL_SCREEN)
        if (!notifications(ctx)) add(HealthItem.NOTIFICATIONS)
        if (!battery(ctx)) add(HealthItem.BATTERY)
        if (!overlay(ctx)) add(HealthItem.OVERLAY)
    }

    fun label(ctx: Context, item: HealthItem): String = ctx.getString(
        when (item) {
            HealthItem.FULL_SCREEN -> R.string.health_full_screen
            HealthItem.NOTIFICATIONS -> R.string.health_notifications
            HealthItem.BATTERY -> R.string.health_battery
            HealthItem.OVERLAY -> R.string.health_overlay
        }
    )

    /** The phone's own page for that item, so the member lands on the switch itself. */
    fun settingsIntent(ctx: Context, item: HealthItem): Intent {
        val pkg = Uri.parse("package:" + ctx.packageName)
        return when (item) {
            HealthItem.FULL_SCREEN -> Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", pkg)
            HealthItem.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            HealthItem.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
            HealthItem.OVERLAY -> RingLauncher.overlaySettingsIntent(ctx)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** A second page to try when the first one is not on this phone. */
    fun fallbackIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * MIUI (Xiaomi, Redmi, POCO) keeps its own autostart switch and publishes no state for it: an
     * app can open the page but cannot read whether it is on, so the row says it is unknown there
     * instead of guessing. Other phones have no such switch and get no row.
     */
    fun isMiui(): Boolean {
        val maker = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco")
    }

    /** MIUI's own autostart page for this app; null when this phone has no such page. */
    fun miuiAutostartIntent(ctx: Context): Intent? {
        if (!isMiui()) return null
        val candidates = listOf(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            ),
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity"
            )
        )
        for (component in candidates) {
            val intent = Intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(ctx.packageManager) != null) return intent
        }
        return null
    }
}
