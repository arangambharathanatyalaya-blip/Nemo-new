
package com.nemo.ai

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

object ChatClassReminders {

    private const val PREFS = "nemo_chat_class_reminders"
    private const val CHANNEL = "nemo_chat_class_once"

    private const val ACTION_FIRE =
        "com.nemo.ai.CHAT_CLASS_REMINDER_FIRE"

    private const val EXTRA_ID = "chat_class_id"
    private const val EXTRA_STAGE = "chat_class_stage"

    private const val STAGE_BEFORE = "before"
    private const val STAGE_START = "start"

    private const val PENDING_TEXT = "pending_ampm_text"
    private const val PENDING_TIME = "pending_ampm_timestamp"

    private const val PENDING_APP_TEXT = "pending_app_text"
    private const val PENDING_APP_TIME = "pending_app_timestamp"

    private const val PENDING_TIMEOUT = 30 * 60 * 1000L

    private val timePattern = Regex(
        """(?<!\d)(2[0-3]|1[0-9]|0?[0-9])(?:(?:\s*:\s*|\s+)([0-5][0-9]))?\s*(AM|PM)?\b""",
        RegexOption.IGNORE_CASE
    )

    private val linkPattern = Regex(
        """(?i)\b(?:https?://)?(?:meet\.google\.com|[\w.-]*zoom\.us|[\w.-]*arattai\.com)(?:/[^\s,]*)?"""
    )

    fun handle(context: Context, message: String): String? {

        val text = message.trim()
        if (text.isBlank()) return null

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val now = System.currentTimeMillis()

        // Handle pending app selection.
        val pendingApp = prefs.getString(PENDING_APP_TEXT, null)
        val pendingAppTime = prefs.getLong(PENDING_APP_TIME, 0L)

        if (pendingApp != null) {
            if (now - pendingAppTime > PENDING_TIMEOUT) {
                clearPendingApp(prefs)
            } else {
                val answer = text.lowercase(Locale.ROOT).trim()

                if (answer in listOf("cancel", "stop", "no")) {
                    clearPendingApp(prefs)
                    return "Okay, I've cancelled that class reminder request."
                }

                val selectedApp = detectPlatform(text)

                if (selectedApp != null) {
                    clearPendingApp(prefs)
                    return handle(context, "$pendingApp on $selectedApp")
                }

                if (!containsClass(text)) {
                    return "Which app should I open: Google Meet, Zoom or Arattai?"
                }

                clearPendingApp(prefs)
            }
        }

        // Handle pending AM/PM answer.
        val pending = prefs.getString(PENDING_TEXT, null)
        val pendingTime = prefs.getLong(PENDING_TIME, 0L)

        if (pending != null) {

            if (now - pendingTime > PENDING_TIMEOUT) {
                clearPending(prefs)
            } else {

                val answer = text.lowercase(Locale.ROOT)
                    .replace(".", "")
                    .trim()

                if (answer in listOf("cancel", "stop", "no")) {
                    clearPending(prefs)
                    return "Okay, I've cancelled that class reminder request."
                }

                val meridiem = when (answer) {
                    "am", "a m", "morning" -> "AM"
                    "pm", "p m", "evening" -> "PM"
                    else -> null
                }

                if (meridiem != null) {
                    clearPending(prefs)

                    val pendingTimeMatch = Regex(
                        """(\b(?:at|by)\s+(?:2[0-3]|1[0-9]|0?[0-9])(?:(?:\s*:\s*|\s+)[0-5][0-9])?)\b""",
                        RegexOption.IGNORE_CASE
                    ).find(pending)

                    val updated = if (pendingTimeMatch != null) {
                        pending.replaceRange(
                            pendingTimeMatch.range,
                            "${pendingTimeMatch.value} $meridiem"
                        )
                    } else {
                        "$pending $meridiem"
                    }

                    return handle(context, updated)
                }

                if (!containsClass(text)) {
                    return "Is the class time AM or PM? Please reply AM or PM."
                }

                clearPending(prefs)
            }
        }

        if (!containsClass(text)) return null

        // Extract optional link, including links without https://.
        val rawLink = linkPattern.find(text)?.value
            ?.trimEnd('.', ')', ']')
            ?: ""

        val link = if (rawLink.isNotBlank()) {
            if (
                rawLink.startsWith("http://", true) ||
                rawLink.startsWith("https://", true)
            ) {
                rawLink
            } else {
                "https://$rawLink"
            }
        } else {
            ""
        }

        if (link.isNotBlank()) {
            val uri = Uri.parse(link)

            if (
                uri.scheme !in listOf("http", "https") ||
                uri.host.isNullOrBlank()
            ) {
                return "Please provide a valid class link."
            }
        }

        val platformMatch = detectPlatform(text)
        val platform = platformMatch ?: ""

        // Prefer time after "at" or "by".
        val atMatch = Regex(
            """\b(?:at|by)\s+((?:2[0-3]|1[0-9]|0?[0-9])(?:(?:\s*:\s*|\s+)[0-5][0-9])?\s*(?:AM|PM)?)\b""",
            RegexOption.IGNORE_CASE
        ).find(text)

        val timeMatch: TimeData? = if (atMatch != null) {

            val value = atMatch.groupValues[1]
            val local = timePattern.find(value)

            local?.let { match ->
                val start = atMatch.range.first +
                    atMatch.value.indexOf(value) +
                    match.range.first

                TimeData(
                    hour = match.groupValues[1].toInt(),
                    minute = match.groupValues[2]
                        .takeIf { it.isNotBlank() }
                        ?.toInt() ?: 0,
                    meridiem = match.groupValues[3].uppercase(Locale.ROOT),
                    start = start
                )
            }

        } else {

            val match = timePattern.findAll(text).lastOrNull()

            match?.let {
                TimeData(
                    hour = it.groupValues[1].toInt(),
                    minute = it.groupValues[2]
                        .takeIf { value -> value.isNotBlank() }
                        ?.toInt() ?: 0,
                    meridiem = it.groupValues[3].uppercase(Locale.ROOT),
                    start = it.range.first
                )
            }
        }

        if (timeMatch == null) {
            return "Please include the class time, for example: Maths class at 10:25 AM tomorrow."
        }

        if (
            timeMatch.meridiem.isBlank() &&
            timeMatch.hour in 1..12
        ) {
            prefs.edit()
                .putString(PENDING_TEXT, text)
                .putLong(PENDING_TIME, now)
                .apply()

            val display = String.format(
                Locale.getDefault(),
                "%d:%02d",
                timeMatch.hour,
                timeMatch.minute
            )

            return "Is your class at $display AM or PM? Please reply AM or PM."
        }

        var hour = timeMatch.hour
        val minute = timeMatch.minute

        when (timeMatch.meridiem) {
            "AM" -> if (hour == 12) hour = 0
            "PM" -> if (hour < 12) hour += 12
        }

        if (hour !in 0..23 || minute !in 0..59) {
            return "Please check the class time."
        }

        val dateMatch = Regex(
            """\b(today|tomorrow|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)\b""",
            RegexOption.IGNORE_CASE
        ).find(text)

        val dateText = dateMatch?.value?.lowercase(Locale.ROOT)

        val calendar = Calendar.getInstance().apply {
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }

        when (dateText) {

            "tomorrow" -> {
                calendar.add(Calendar.DAY_OF_YEAR, 1)
            }

            "monday", "tuesday", "wednesday",
            "thursday", "friday", "saturday", "sunday" -> {

                val target = when (dateText) {
                    "sunday" -> Calendar.SUNDAY
                    "monday" -> Calendar.MONDAY
                    "tuesday" -> Calendar.TUESDAY
                    "wednesday" -> Calendar.WEDNESDAY
                    "thursday" -> Calendar.THURSDAY
                    "friday" -> Calendar.FRIDAY
                    else -> Calendar.SATURDAY
                }

                val currentDay = calendar.get(Calendar.DAY_OF_WEEK)
                var days = (target - currentDay + 7) % 7

                if (days == 0 && calendar.timeInMillis <= now) {
                    days = 7
                }

                calendar.add(Calendar.DAY_OF_YEAR, days)
            }

            "today" -> {
                if (calendar.timeInMillis <= now) {
                    return "That class time has already passed today. Please give a future time."
                }
            }

            else -> {
                if (calendar.timeInMillis <= now) {
                    calendar.add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        }

        val classTime = calendar.timeInMillis

        if (classTime <= now) {
            return "That class time has already passed. Please give a future time."
        }

        var className = text.substring(0, timeMatch.start)
            .replace(
                Regex("""(?i)^\s*(nemo[, ]*|please\s+)?"""),
                ""
            )
            .replace(
                Regex("""(?i)\s+(at|by)\s*$"""),
                ""
            )
            .trim(' ', ',', '-', ':')

        if (!className.contains("class", ignoreCase = true)) {
            return "Please include the class name, for example: Maths class at 10 AM tomorrow."
        }

        className = className
            .replace(Regex("""\s+"""), " ")
            .trim()

        // Do not silently assume Online.
        if (platform.isBlank() && link.isBlank()) {
            prefs.edit()
                .putString(PENDING_APP_TEXT, text)
                .putLong(PENDING_APP_TIME, now)
                .apply()

            return "Which app should I open for this class: Google Meet, Zoom or Arattai?"
        }

        val finalPlatform = when {
            link.isNotBlank() && platform.isNotBlank() -> platform
            link.isNotBlank() -> platformFromLink(link)
            else -> platform
        }

        val id = UUID.randomUUID().hashCode()
            .let {
                if (it == Int.MIN_VALUE) 1 else abs(it)
            }
            .coerceAtLeast(1)

        prefs.edit().putString(
            "reminder_$id",
            "$className\n$finalPlatform\n$link\n$classTime"
        ).apply()

        val alarmManager = context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        val beforeTime = classTime - 15 * 60 * 1000L

        val beforeScheduled = scheduleAlarm(
            context,
            alarmManager,
            id,
            STAGE_BEFORE,
            maxOf(beforeTime, now)
        )

        val startScheduled = scheduleAlarm(
            context,
            alarmManager,
            id,
            STAGE_START,
            classTime
        )

        if (!beforeScheduled || !startScheduled) {

            cancelAlarm(context, id, STAGE_BEFORE)
            cancelAlarm(context, id, STAGE_START)

            prefs.edit()
                .remove("reminder_$id")
                .apply()

            return "Nemo couldn't schedule this class reminder. Please check Alarms and reminders permission."
        }

        val displayHour = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }

        val suffix = if (hour < 12) "AM" else "PM"

        val formattedTime = String.format(
            Locale.getDefault(),
            "%02d:%02d %s",
            displayHour,
            minute,
            suffix
        )

        val dateDescription = when (dateText) {

            "tomorrow" -> "tomorrow"
            "today" -> "today"

            null -> {
                val today = Calendar.getInstance()

                if (
                    calendar.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
                    calendar.get(Calendar.DAY_OF_YEAR) ==
                    today.get(Calendar.DAY_OF_YEAR)
                ) "today" else "tomorrow"
            }

            else -> dateText.replaceFirstChar {
                it.uppercase()
            }
        }

        return "Class reminder saved! 🎓\n" +
            "$className\n" +
            "Time: $formattedTime ($dateDescription)\n" +
            "Platform: $finalPlatform\n\n" +
            "I'll notify you 15 minutes before the class and again when it starts."
    }

    private fun containsClass(text: String): Boolean {
        return Regex(
            """\bclass\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(text)
    }

    private fun detectPlatform(text: String): String? {
        val match = Regex(
            """(?i)\b(Google\s*Meet|Meet|Zoom|Arattai)\b"""
        ).find(text) ?: return null

        return when (
            match.groupValues[1].lowercase(Locale.ROOT)
        ) {
            "google meet", "meet" -> "Google Meet"
            "zoom" -> "Zoom"
            "arattai" -> "Arattai"
            else -> null
        }
    }

    private fun platformFromLink(link: String): String {
        val host = Uri.parse(link).host.orEmpty().lowercase(Locale.ROOT)

        return when {
            host.contains("meet.google.com") -> "Google Meet"
            host.contains("zoom.us") -> "Zoom"
            host.contains("arattai") -> "Arattai"
            else -> "Online link"
        }
    }

    private fun clearPending(prefs: SharedPreferences) {
        prefs.edit()
            .remove(PENDING_TEXT)
            .remove(PENDING_TIME)
            .apply()
    }

    private fun clearPendingApp(prefs: SharedPreferences) {
        prefs.edit()
            .remove(PENDING_APP_TEXT)
            .remove(PENDING_APP_TIME)
            .apply()
    }

    private data class TimeData(
        val hour: Int,
        val minute: Int,
        val meridiem: String,
        val start: Int
    )

    private fun scheduleAlarm(
        context: Context,
        alarmManager: AlarmManager,
        id: Int,
        stage: String,
        time: Long
    ): Boolean {

        val intent = Intent(
            context,
            ChatClassReminderReceiver::class.java
        ).apply {
            action = ACTION_FIRE
            data = Uri.parse("nemo-chat-class://$id/$stage")
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_STAGE, stage)
        }

        val requestCode = if (stage == STAGE_BEFORE) {
            id
        } else {
            id xor 0x40000000
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        return try {

            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pendingIntent
                )
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pendingIntent
                )
            }

            true

        } catch (_: Exception) {
            false
        }
    }

    private fun cancelAlarm(
        context: Context,
        id: Int,
        stage: String
    ) {

        val requestCode = if (stage == STAGE_BEFORE) {
            id
        } else {
            id xor 0x40000000
        }

        val intent = Intent(
            context,
            ChatClassReminderReceiver::class.java
        ).apply {
            action = ACTION_FIRE
            data = Uri.parse("nemo-chat-class://$id/$stage")
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or
                PendingIntent.FLAG_IMMUTABLE
        )

        pendingIntent?.let {

            val manager = context.getSystemService(
                Context.ALARM_SERVICE
            ) as AlarmManager

            manager.cancel(it)
            it.cancel()
        }
    }

    private fun getPlatformIntent(
        context: Context,
        platform: String,
        link: String
    ): Pair<Intent, Boolean> {

        // Explicit link always takes priority.
        if (link.isNotBlank()) {
            return Pair(
                Intent(Intent.ACTION_VIEW, Uri.parse(link))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                true
            )
        }

        val packages = when {

            platform.equals("Google Meet", true) -> listOf(
                "com.google.android.apps.tachyon",
                "com.google.android.apps.meetings"
            )

            platform.equals("Zoom", true) -> listOf(
                "us.zoom.videomeetings"
            )

            platform.equals("Arattai", true) -> listOf(
                "com.zoho.arattai",
                "com.arattai"
            )

            else -> emptyList()
        }

        for (packageName in packages) {

            val launchIntent =
                context.packageManager.getLaunchIntentForPackage(
                    packageName
                )

            if (launchIntent != null) {

                launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )

                return Pair(launchIntent, true)
            }
        }

        return Pair(
            Intent(context, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            false
        )
    }

    internal fun deliver(
        context: Context,
        id: Int,
        stage: String
    ) {

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val saved = prefs.getString("reminder_$id", null) ?: return
        val parts = saved.split('\n')

        if (parts.size != 4) {
            prefs.edit().remove("reminder_$id").apply()
            return
        }

        val className = parts[0]
        val platform = parts[1]
        val link = parts[2]

        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    "Chat class reminders",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        val (openIntent, appAvailable) = getPlatformIntent(
            context,
            platform,
            link
        )

        val contentIntent = PendingIntent.getActivity(
            context,
            id + if (stage == STAGE_BEFORE) 100000 else 200000,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val notification = if (stage == STAGE_BEFORE) {

            builder
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Class in 15 minutes 🎓")
                .setContentText("$className on $platform")
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .build()

        } else {

            builder
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Class starting now: $className")
                .setContentText(
                    when {
                        link.isNotBlank() ->
                            "Tap to open your $platform class."

                        appAvailable ->
                            "Tap to open $platform."

                        else ->
                            "$platform could not be opened. Tap to open Nemo."
                    }
                )
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .build()
        }

        manager.notify(
            if (stage == STAGE_BEFORE) id else id + 1,
            notification
        )

        // Remove the saved reminder after the start notification.
        if (stage == STAGE_START) {
            prefs.edit()
                .remove("reminder_$id")
                .apply()
        }
    }
}

class ChatClassReminderReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {

        if (intent.action != "com.nemo.ai.CHAT_CLASS_REMINDER_FIRE") {
            return
        }

        val id = intent.getIntExtra("chat_class_id", -1)
        val stage = intent.getStringExtra("chat_class_stage") ?: return

        if (id != -1 && stage in listOf("before", "start")) {
            ChatClassReminders.deliver(context, id, stage)
        }
    }
}
