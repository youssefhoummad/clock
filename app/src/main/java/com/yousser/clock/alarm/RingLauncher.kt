package com.yousser.clock.alarm

import android.content.Context
import android.content.Intent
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
 */
object RingLauncher {
    /** True when the app may open the ring screen over whatever is on the screen. */
    fun canOpenOverApps(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx)

    /** Opens the ring screen; false when the app is not allowed to, and the notification stands in. */
    fun open(ctx: Context, kind: String, id: Int): Boolean {
        if (!canOpenOverApps(ctx)) return false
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
