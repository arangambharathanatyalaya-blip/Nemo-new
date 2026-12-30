
package com.nemo.ai

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.Calendar
import java.util.Locale
import java.util.UUID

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

    private const val PENDING_TIMEOUT = 30 * 60 * 1000L

    private val timePattern = Regex(
        """(?<!\d)(2[0-3]|1[0-9]|0?[0-9]|[1-9])(?:(?:\s*:\s*|\s+)([0-5][0-9]))?\s*(AM|PM)?\b""",
        RegexOption.IGNORE_CASE
    )

    fun handle(context: Context, message: String): String? {
        val text = message.trim()
        if (text.isBlank()) return null

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        // Handle the answer to Nemo's pending AM/PM question.
        val pending = prefs.getString(PENDING_TEXT, null)
        val pendingTime = prefs.getLong(PENDING_TIME, 0L)

        if (pending != null) {
            if (System.currentTimeMillis() - pendingTime > PENDING_TIMEOUT) {
                prefs.edit()
                    .remove(PENDING_TEXT)
                    .remove(PENDING_TIME)
                    .apply()
            } else {
                val answer = text.lowercase(Locale.ROOT)
                    .replace(".", "")
                    .trim()

                if (answer in listOf("cancel", "stop", "no")) {
                    prefs.edit()
                        .remove(PENDING_TEXT)
                        .remove(PENDING_TIME)
                        .apply()

                    return "Okay, I've cancelled that class reminder request."
                }

                val meridiem = when (answer) {
                    "am", "a m", "morning" -> "AM"
                    "pm", "p m", "evening" -> "PM"
                    else -> null
                }

                if (meridiem != null) {
                    prefs.edit()
                        .remove(PENDING_TEXT)
                        .remove(PENDING_TIME)
                        .apply()

                    val timeRegex = Regex(
                        """(\b(?:at|by)\s+(?:2[0-3]|1[0-9]|0?[0-9]|[1-9])(?:(?:\s*:\s*|\s+)[0-5][0-9])?)\b""",
                        RegexOption.IGNORE_CASE
                    )

                    val updated = timeRegex.replaceFirst(
                        pending
                    ) { match ->
                        "${match.value} $meridiem"
                    }

                    return handle(context, updated)
                }

                // A new class request can replace the pending request.
                if (!Regex(
                        """\bclass\b""",
                        RegexOption.IGNORE_CASE
                    ).containsMatchIn(text)
                ) {
                    return "Is the class at AM or PM? Please reply AM or PM."
                }
            }
        }

        if (!Regex(
                """\bclass\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(text)
        ) return null

        /*
         * Prefer the time immediately after "at" or "by".
         * This avoids reading numbers in phrases like
         * "Class 11 at 6:30 PM".
         */
        val atMatch = Regex(
            """\b(?:at|by)\s+((?:2[0-3]|1[0-9]|0?[0-9]|[1-9])(?:(?:\s*:\s*|\s+)[0-5][0-9])?\s*(?:AM|PM)?)\b""",
            RegexOption.IGNORE_CASE
        ).find(text)

        val timeMatch = if (atMatch != null) {
            val value = atMatch.groupValues[1]
            val local = timePattern.find(value)

            local?.let {
                TimeData(
                    hour = it.groupValues[1].toInt(),
                    minute = it.groupValues[2]
                        .takeIf(String::isNotBlank)
                        ?.toInt() ?: 0,
                    meridiem = it.groupValues[3].uppercase(Locale.ROOT),
                    start = atMatch.range.first +
                        atMatch.value.indexOf(value),
                    end = atMatch.range.first +
                        atMatch.value.indexOf(value) +
                        it.range.last + 1
                )
            }
        } else {
            val matches = timePattern.findAll(text).toList()

            if (matches.isEmpty()) null
            else {
                val match = matches.last()

                TimeData(
                    hour = match.groupValues[1].toInt(),
                    minute = match.groupValues[2]
                        .takeIf(String::isNotBlank)
                        ?.toInt() ?: 0,
                    meridiem = match.groupValues[3].uppercase(Locale.ROOT),
                    start = match.range.first,
                    end = match.range.last + 1
                )
            }
        } ?: return "Please include the class time, for example: Paatu class at 10:25 AM tomorrow."

        // Never guess AM or PM for ambiguous 1–12 hour times.
        if (
            timeMatch.meridiem.isBlank() &&
            timeMatch.hour in 1..12
        ) {
            prefs.edit()
                .putString(PENDING_TEXT, text)
                .putLong(PENDING_TIME, System.currentTimeMillis())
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

        val now = System.currentTimeMillis()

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

                val current = calendar.get(Calendar.DAY_OF_WEEK)
                var days = (target - current + 7) % 7

                if (days == 0 && calendar.timeInMillis <= now) {
                    days = 7
                }

                calendar.add(Calendar.DAY_OF_YEAR, days)
            }

            else -> {
                if (calendar.timeInMillis <= now) {
                    if (dateText == "today") {
                        return "That class time has already passed today. Please give a future time."
                    }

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
            return "Please include the class name, for example: Mirudangam class at 10 AM tomorrow."
        }

        className = className
            .replace(Regex("""\s+"""), " ")
            .trim()

        val linkMatch = Regex(
            """https?://[^\s,]+""",
            RegexOption.IGNORE_CASE
        ).find(text)

        val link = linkMatch?.value
            ?.trimEnd('.', ')', ']')
            ?: ""

        if (link.isNotBlank()) {
            val uri = Uri.parse(link)

            if (
                uri.scheme !in listOf("http", "https") ||
                uri.host.isNullOrBlank()
            ) {
                return "Please provide a valid class link."
            }
        }

        val platformMatch = Regex(
            """(?i)\bon\s+(Google Meet|Zoom|Arattai)\b"""
        ).find(text)

        val platform = platformMatch
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?: "Online"

        val id = UUID.randomUUID().hashCode()
            .let {
                if (it == Int.MIN_VALUE) 1
                else kotlin.math.abs(it)
            }
            .coerceAtLeast(1)

        prefs.edit().putString(
            "reminder_$id",
            "$className\n$platform\n$link\n$classTime"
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
            "Platform: $platform\n\n" +
            "I'll notify you 15 minutes before the class and again when it starts."
    }

    private data class TimeData(
        val hour: Int,
        val minute: Int,
        val meridiem: String,
        val start: Int,
        val end: Int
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

        if (link.isNotBlank()) {
            return Pair(
                Intent(Intent.ACTION_VIEW, Uri.parse(link))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                true
            )
        }

        val packages = when {
            platform.contains("Google Meet", true) -> listOf(
                "com.google.android.apps.tachyon",
                "com.google.android.apps.meetings"
            )

            platform.contains("Zoom", true) -> listOf(
                "us.zoom.videomeetings"
            )

            platform.contains("Arattai", true) -> listOf(
                "com.aratai.chat"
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
                            "$platform is not installed. Tap to open Nemo."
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

        if (stage == STAGE_START) {
            prefs.edit().remove("reminder_$id").apply()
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
