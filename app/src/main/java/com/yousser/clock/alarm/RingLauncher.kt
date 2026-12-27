package com.yousser.clock.alarm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Opens the ring screen directly when the app is allowed to.
 *
 * Android opens the ring notification's full-screen intent by itself only while the phone is locked
 * or its screen is off. While the member is using the phone the alarm would stay a banner, which is
 * not how an alarm should behave, so the app opens the ring screen itself. That start is allowed
 * when the app may appear over other apps, which is also the permission a Xiaomi phone asks for
 * before it lets an alarm take the screen.
 *
 * The permission is not a promise: a phone may still refuse the start. The ring screen therefore
 * reports that it is really on the screen, and the ring service falls back to the notification when
 * it never comes up.
 */
object RingLauncher {
    /** True once the ring screen has come to the front for the ring that is playing. */
    @Volatile
    var screenShown: Boolean = false
        private set

    /** Called by the ring screen itself: the start went through and the alarm is on the screen. */
    fun noteScreenShown() {
        screenShown = true
    }

    /** True when the app may open the ring screen over whatever is on the screen. */
    fun canOpenOverApps(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx)

    /**
     * The system page where this app is allowed to appear over other apps. Android 14's Settings
     * shows the whole list for the plain action, so the app's own details page is asked for first;
     * a phone that does not have it (MIUI has its own page) gets the standard action instead.
     */
    fun overlaySettingsIntent(ctx: Context): Intent {
        val details = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            .setClassName("com.android.settings", "com.android.settings.Settings\$DrawOverlayDetailsActivity")
            .putExtra("android.provider.extra.APP_PACKAGE", ctx.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (details.resolveActivity(ctx.packageManager) != null) return details
        return Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Opens the ring screen; false when the app is not allowed to, and the notification stands in. */
    fun open(ctx: Context, kind: String, id: Int): Boolean {
        if (!canOpenOverApps(ctx)) return false
        screenShown = false
        val intent = Intent(ctx, RingActivity::class.java)
            .putExtra(RingService.EXTRA_KIND, kind)
            .putExtra(RingService.EXTRA_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return try {
            ctx.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
