package com.example.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object ScheduleNotificationChannels {

    const val CHANNEL_ACTIVITY_START = "activity_start_channel_v2"
    private const val LEGACY_CHANNEL_ACTIVITY_START = "activity_start_channel"
    const val CHANNEL_ACTIVITY_END = "activity_end_channel"

    const val EXTRA_PROMPT_TYPE = "extra_prompt_type"
    const val EXTRA_BLOCK_ID = "extra_block_id"
    const val EXTRA_DATE_KEY = "extra_date_key"
    const val EXTRA_EXPAND_DECLINE = "extra_expand_decline"
    const val EXTRA_EXTEND_MINUTES = "extra_extend_minutes"
    const val EXTRA_OWNER_KEY = "extra_owner_key"

    const val PROMPT_START = "start"
    const val PROMPT_FOCUS = "focus"
    const val PROMPT_END = "end"
    const val PROMPT_END_CONTINUE = "end_continue"

    const val ACTION_TRIGGER_START = "com.example.action.TRIGGER_START"
    const val ACTION_TRIGGER_END = "com.example.action.TRIGGER_END"
    const val ACTION_END_TIMEOUT_AUTO_FINISH = "com.example.action.END_TIMEOUT_AUTO_FINISH"
    const val ACTION_START_NOW = "com.example.action.START_NOW"
    const val ACTION_FINISH_NOW = "com.example.action.FINISH_NOW"
    const val ACTION_EXTEND_ACTIVITY = "com.example.action.EXTEND_ACTIVITY"
    const val ACTION_END_NOTIFICATION_DISMISSED = "com.example.action.END_NOTIFICATION_DISMISSED"

    private val START_VIBRATION_PATTERN = longArrayOf(0L, 180L, 90L, 180L)

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ACTIVITY_START) }

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val startChannel = NotificationChannel(
            CHANNEL_ACTIVITY_START,
            "Scheduled Activity Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Heads-up and lock-screen alert when a planned activity starts."
            setSound(soundUri, audioAttrs)
            enableLights(true)
            enableVibration(true)
            vibrationPattern = START_VIBRATION_PATTERN
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        // End warning is silent while remaining high-priority and visible on the lock screen.
        val endChannel = NotificationChannel(
            CHANNEL_ACTIVITY_END,
            context.getString(R.string.notif_end_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_end_channel_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannel(startChannel)
        manager.createNotificationChannel(endChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return runCatching { manager.canUseFullScreenIntent() }.getOrDefault(false)
    }

    fun startNotificationId(blockId: String): Int =
        10_000 + (blockId.hashCode() and 0x00FFFFFF)

    fun endNotificationId(blockId: String): Int =
        20_000 + (blockId.hashCode() and 0x00FFFFFF)

    fun buildMainActivityIntent(
        context: Context,
        promptType: String,
        blockId: String,
        dateKey: String,
        expandDecline: Boolean = false,
        ownerKey: String? = null
    ): Intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_PROMPT_TYPE, promptType)
        putExtra(EXTRA_BLOCK_ID, blockId)
        putExtra(EXTRA_DATE_KEY, dateKey)
        putExtra(EXTRA_EXPAND_DECLINE, expandDecline)
        if (!ownerKey.isNullOrBlank()) putExtra(EXTRA_OWNER_KEY, ownerKey)
    }

    @SuppressLint("MissingPermission")
    fun showActivityStartNotification(
        context: Context,
        blockId: String,
        blockLabel: String,
        startTime: String,
        endTime: String,
        dateKey: String,
        ownerKey: String? = null
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return

        val contentPi = PendingIntent.getActivity(
            context,
            ("open_start_${ownerKey.orEmpty()}_$blockId").hashCode(),
            buildMainActivityIntent(context, PROMPT_START, blockId, dateKey, expandDecline = false, ownerKey = ownerKey),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val fullScreenPi = PendingIntent.getActivity(
            context,
            ("fullscreen_start_${ownerKey.orEmpty()}_$blockId").hashCode(),
            buildMainActivityIntent(context, PROMPT_START, blockId, dateKey, expandDecline = false, ownerKey = ownerKey),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Direct Activity PendingIntent so Android 12+ reliably launches Focus Mode when user taps Start Focus
        val startFocusPi = PendingIntent.getActivity(
            context,
            ("action_start_focus_${ownerKey.orEmpty()}_$blockId").hashCode(),
            buildMainActivityIntent(context, PROMPT_FOCUS, blockId, dateKey, expandDecline = false, ownerKey = ownerKey),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notNowPi = PendingIntent.getActivity(
            context,
            ("action_not_now_${ownerKey.orEmpty()}_$blockId").hashCode(),
            buildMainActivityIntent(context, PROMPT_START, blockId, dateKey, expandDecline = true, ownerKey = ownerKey),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVITY_START)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setSubText("Scheduled Now")
            .setContentTitle(blockLabel)
            .setContentText("Ready to focus on $blockLabel and get it done?")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Ready to focus on $blockLabel and get it done? ($startTime – $endTime)")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(soundUri)
            .setVibrate(START_VIBRATION_PATTERN)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .addAction(0, "Start Focus", startFocusPi)
            .addAction(0, "Not Now", notNowPi)

        if (canUseFullScreenIntent(context)) {
            builder.setFullScreenIntent(fullScreenPi, true)
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(startNotificationId(blockId), builder.build())
        }
    }

    fun buildFinishNowPendingIntent(
        context: Context,
        dateKey: String,
        blockId: String,
        ownerKey: String? = null
    ): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_FINISH_NOW
            data = Uri.parse("sketchbook://schedule/finish/$dateKey/$blockId")
            putExtra(EXTRA_BLOCK_ID, blockId)
            putExtra(EXTRA_DATE_KEY, dateKey)
            if (!ownerKey.isNullOrBlank()) putExtra(EXTRA_OWNER_KEY, ownerKey)
        }
        return PendingIntent.getBroadcast(
            context,
            ("action_finish_now_${ownerKey.orEmpty()}_${dateKey}_$blockId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildExtendPendingIntent(
        context: Context,
        dateKey: String,
        blockId: String,
        extendMinutes: Int,
        ownerKey: String? = null
    ): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_EXTEND_ACTIVITY
            data = Uri.parse("sketchbook://schedule/extend/$dateKey/$blockId/$extendMinutes")
            putExtra(EXTRA_BLOCK_ID, blockId)
            putExtra(EXTRA_DATE_KEY, dateKey)
            putExtra(EXTRA_EXTEND_MINUTES, extendMinutes)
            if (!ownerKey.isNullOrBlank()) putExtra(EXTRA_OWNER_KEY, ownerKey)
        }
        return PendingIntent.getBroadcast(
            context,
            ("action_extend_${ownerKey.orEmpty()}_${extendMinutes}_${dateKey}_$blockId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildEndDismissedPendingIntent(
        context: Context,
        dateKey: String,
        blockId: String,
        ownerKey: String? = null
    ): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ACTION_END_NOTIFICATION_DISMISSED
            data = Uri.parse("sketchbook://schedule/dismissed/$dateKey/$blockId")
            putExtra(EXTRA_BLOCK_ID, blockId)
            putExtra(EXTRA_DATE_KEY, dateKey)
            if (!ownerKey.isNullOrBlank()) putExtra(EXTRA_OWNER_KEY, ownerKey)
        }
        return PendingIntent.getBroadcast(
            context,
            ("action_end_dismissed_${ownerKey.orEmpty()}_${dateKey}_$blockId").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun formatRemainingSecondsLabel(seconds: Int): String {
        val safeSec = seconds.coerceAtLeast(0)
        return if (safeSec == 1) "1 second remaining" else "$safeSec seconds remaining"
    }

    private fun applyCountdownToRemoteViews(
        views: RemoteViews,
        remainingFocusMs: Long?,
        isPaused: Boolean,
        elapsedRealtimeMs: Long
    ) {
        if (remainingFocusMs == null) {
            views.setViewVisibility(R.id.notif_end_chronometer, View.GONE)
            views.setViewVisibility(R.id.notif_end_countdown_paused, View.GONE)
            return
        }
        val safeRemainingMs = remainingFocusMs.coerceAtLeast(0L)
        val remainingSec = ((safeRemainingMs + 999L) / 1000L).toInt().coerceAtLeast(0)
        val baseElapsedMs = elapsedRealtimeMs + safeRemainingMs
        when {
            isPaused -> {
                views.setChronometer(R.id.notif_end_chronometer, baseElapsedMs, "%s remaining", false)
                views.setViewVisibility(R.id.notif_end_chronometer, View.GONE)
                views.setViewVisibility(R.id.notif_end_countdown_paused, View.VISIBLE)
                views.setTextViewText(
                    R.id.notif_end_countdown_paused,
                    "Paused • ${formatRemainingSecondsLabel(remainingSec)}"
                )
            }
            safeRemainingMs <= 0L -> {
                views.setChronometer(R.id.notif_end_chronometer, elapsedRealtimeMs, "%s remaining", false)
                views.setViewVisibility(R.id.notif_end_chronometer, View.GONE)
                views.setViewVisibility(R.id.notif_end_countdown_paused, View.VISIBLE)
                views.setTextViewText(
                    R.id.notif_end_countdown_paused,
                    formatRemainingSecondsLabel(0)
                )
            }
            else -> {
                views.setChronometer(R.id.notif_end_chronometer, baseElapsedMs, "%s remaining", true)
                views.setViewVisibility(R.id.notif_end_chronometer, View.VISIBLE)
                views.setViewVisibility(R.id.notif_end_countdown_paused, View.GONE)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun showActivityEndNotification(
        context: Context,
        blockId: String,
        blockLabel: String,
        startTime: String,
        endTime: String,
        dateKey: String,
        allowFullScreenIntent: Boolean = true,
        ownerKey: String? = null,
        remainingFocusMs: Long? = null,
        targetEndWallMs: Long? = null,
        isPaused: Boolean = false,
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        nowWallMs: Long = System.currentTimeMillis()
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return

        val contentPi = PendingIntent.getActivity(
            context,
            ("open_end_${ownerKey.orEmpty()}_${dateKey}_$blockId").hashCode(),
            buildMainActivityIntent(context, PROMPT_END, blockId, dateKey),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val fullScreenPi = PendingIntent.getActivity(
            context,
            ("fullscreen_end_${ownerKey.orEmpty()}_${dateKey}_$blockId").hashCode(),
            buildMainActivityIntent(context, PROMPT_END, blockId, dateKey),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val finishPi = buildFinishNowPendingIntent(context, dateKey, blockId, ownerKey)
        val extend15Pi = buildExtendPendingIntent(context, dateKey, blockId, 15, ownerKey)
        val extend30Pi = buildExtendPendingIntent(context, dateKey, blockId, 30, ownerKey)
        val extend60Pi = buildExtendPendingIntent(context, dateKey, blockId, 60, ownerKey)
        val dismissedPi = buildEndDismissedPendingIntent(context, dateKey, blockId, ownerKey)

        val safeRemainingMs = remainingFocusMs?.coerceAtLeast(0L)
        val remainingSec = safeRemainingMs?.let { ((it + 999L) / 1000L).toInt().coerceAtLeast(0) }
        val effectiveTargetWallMs = when {
            targetEndWallMs != null -> targetEndWallMs
            safeRemainingMs != null -> nowWallMs + safeRemainingMs
            else -> null
        }

        val titleText = if (isPaused) "$blockLabel • Paused" else "$blockLabel • Ending Soon"
        val countdownLabel = remainingSec?.let { formatRemainingSecondsLabel(it) }
        val promptText = when {
            isPaused && countdownLabel != null ->
                "Paused • $countdownLabel ($startTime – $endTime)"
            countdownLabel != null ->
                "$countdownLabel • Finished or need more time? ($startTime – $endTime)"
            else ->
                "Have you finished this activity or do you need more time? ($startTime – $endTime)"
        }
        val shortPromptText = when {
            isPaused && countdownLabel != null -> "Paused • $countdownLabel"
            countdownLabel != null -> "$countdownLabel ($startTime – $endTime)"
            else -> "Finished or need more time? ($startTime – $endTime)"
        }

        val compactViews = RemoteViews(context.packageName, R.layout.notification_activity_end_compact).apply {
            setTextViewText(R.id.notif_end_title, titleText)
            setTextViewText(R.id.notif_end_subtitle, shortPromptText)
            applyCountdownToRemoteViews(this, safeRemainingMs, isPaused, elapsedRealtimeMs)
        }

        val headsUpViews = RemoteViews(context.packageName, R.layout.notification_activity_end_heads_up).apply {
            setTextViewText(R.id.notif_end_title, titleText)
            setTextViewText(R.id.notif_end_subtitle, shortPromptText)
            applyCountdownToRemoteViews(this, safeRemainingMs, isPaused, elapsedRealtimeMs)
            setOnClickPendingIntent(R.id.btn_end_complete, finishPi)
            setOnClickPendingIntent(R.id.btn_end_extend_15, extend15Pi)
            setOnClickPendingIntent(R.id.btn_end_extend_30, extend30Pi)
            setOnClickPendingIntent(R.id.btn_end_extend_60, extend60Pi)
        }

        val expandedViews = RemoteViews(context.packageName, R.layout.notification_activity_end_expanded).apply {
            setTextViewText(R.id.notif_end_title, titleText)
            setTextViewText(R.id.notif_end_subtitle, promptText)
            applyCountdownToRemoteViews(this, safeRemainingMs, isPaused, elapsedRealtimeMs)
            setOnClickPendingIntent(R.id.btn_end_complete, finishPi)
            setOnClickPendingIntent(R.id.btn_end_extend_15, extend15Pi)
            setOnClickPendingIntent(R.id.btn_end_extend_30, extend30Pi)
            setOnClickPendingIntent(R.id.btn_end_extend_60, extend60Pi)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVITY_END)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setSubText(if (isPaused) "Focus Paused" else "Focus Ending")
            .setContentTitle(titleText)
            .setContentText(promptText)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(compactViews)
            .setCustomHeadsUpContentView(headsUpViews)
            .setCustomBigContentView(expandedViews)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(null)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(contentPi)
            .setDeleteIntent(dismissedPi)

        if (!isPaused && safeRemainingMs != null && safeRemainingMs > 0L && effectiveTargetWallMs != null) {
            builder
                .setShowWhen(true)
                .setWhen(effectiveTargetWallMs)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else if (safeRemainingMs != null && safeRemainingMs <= 0L) {
            builder
                .setShowWhen(true)
                .setWhen(effectiveTargetWallMs ?: nowWallMs)
                .setUsesChronometer(false)
                .setChronometerCountDown(true)
        } else if (isPaused) {
            builder
                .setShowWhen(false)
                .setUsesChronometer(false)
        }

        if (allowFullScreenIntent && canUseFullScreenIntent(context)) {
            builder.setFullScreenIntent(fullScreenPi, true)
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(endNotificationId(blockId), builder.build())
        }
    }

    fun updateActivityEndNotificationIfActive(
        context: Context,
        blockId: String,
        blockLabel: String,
        startTime: String,
        endTime: String,
        dateKey: String,
        remainingFocusMs: Long,
        targetEndWallMs: Long?,
        isPaused: Boolean,
        ownerKey: String? = null,
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        nowWallMs: Long = System.currentTimeMillis()
    ) {
        if (!isEndNotificationActive(context, blockId)) return
        showActivityEndNotification(
            context = context,
            blockId = blockId,
            blockLabel = blockLabel,
            startTime = startTime,
            endTime = endTime,
            dateKey = dateKey,
            allowFullScreenIntent = false,
            ownerKey = ownerKey,
            remainingFocusMs = remainingFocusMs,
            targetEndWallMs = targetEndWallMs,
            isPaused = isPaused,
            elapsedRealtimeMs = elapsedRealtimeMs,
            nowWallMs = nowWallMs
        )
    }

    fun isEndNotificationActive(context: Context, blockId: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        val targetId = endNotificationId(blockId)
        return runCatching {
            manager.activeNotifications.any { it.id == targetId }
        }.getOrDefault(false)
    }

    fun cancelStartNotificationForBlock(context: Context, blockId: String) {
        NotificationManagerCompat.from(context).cancel(startNotificationId(blockId))
    }

    fun cancelEndNotificationForBlock(context: Context, blockId: String) {
        NotificationManagerCompat.from(context).cancel(endNotificationId(blockId))
    }

    fun cancelNotificationsForBlock(context: Context, blockId: String) {
        val manager = NotificationManagerCompat.from(context)
        manager.cancel(startNotificationId(blockId))
        manager.cancel(endNotificationId(blockId))
    }

    fun cancelAllNotifications(context: Context) {
        NotificationManagerCompat.from(context).cancelAll()
    }
}
