package dev.prime.app

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Raises an alarm when the guard service is switched off while Strict mode is on.
 * Runs outside the guard (alarms), because a stopped guard can't report itself.
 */
object GuardWatch {
    private const val CHANNEL = "guard"
    private const val NOTIF_ID = 77

    /** Check every 15 minutes, and survive reboots via BootReceiver. */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            pi(ctx, 30),
        )
    }

    /** One check soon, e.g. right after the guard is stopped. */
    fun checkSoon(ctx: Context, delayMs: Long = 20_000L) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, pi(ctx, 31))
    }

    private fun pi(ctx: Context, code: Int) = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, GuardWatchReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun check(ctx: Context) {
        Store.init(ctx)
        val down = (Strict.active || StrictRituals.enabled) && !a11yEnabled(ctx)
        if (down) alarm(ctx) else clear(ctx)
    }

    fun clear(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)

    private fun alarm(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName("Guard alerts")
                .setDescription("When Prime's guard stops while Strict mode is on")
                .build()
        )
        val openApp = PendingIntent.getActivity(
            ctx, 40,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openA11y = PendingIntent.getActivity(
            ctx, 41,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val what = if (Strict.active) "Strict mode has ${Strict.left()} left" else "Strict rituals are on"
        val text = "$what, but nothing is being enforced. " +
            "If Prime shows as restricted: App info → ⋮ → Allow restricted settings, then Accessibility → Prime → On."
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_prime)
            .setColor(ACCENT_ARGB)
            .setContentTitle("PRIME'S GUARD IS OFF")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openA11y)
            .addAction(0, "App info", openApp)
            .addAction(0, "Accessibility", openA11y)
            .build()
        try {
            nm.notify(NOTIF_ID, n)
        } catch (_: SecurityException) {
        }
    }
}

class GuardWatchReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = GuardWatch.check(ctx)
}
