
package com.nemo.ai

import android.content.Context
import android.content.Intent

/**
 * Nemo 4.0 command manager.
 *
 * Supports:
 * - Study and chill modes
 * - Nickname and personality
 * - Language and voice settings
 * - Emoji preferences
 * - Answer length and format
 * - Arattai message sharing
 */
object Cmd {

    private val I = RegexOption.IGNORE_CASE

    private val STUDY_ON = Regex(
        "\\b(?:i(?:'m| am)?\\s*(?:going to|gonna|will|want to|about to|ready to|need to)\\s*study|let'?s study|lets study|study mode(?: on)?|start(?:ing)?\\s*(?:to\\s*)?study(?:ing)?|time to study|study time|let me study|going to study)\\b",
        I
    )

    private val CHILL_ON = Regex(
        "\\b(?:done (?:with )?studying|finished studying|stop(?:ped)? studying|study (?:mode )?(?:off|over|done)|chill mode|break time|take a break|taking a break|i'?m done for (?:today|now)|let'?s chill|lets chill|free time|relax mode)\\b",
        I
    )

    private val SUBJ = Regex(
        "\\b(physics|chemistry|maths?|mathematics)\\b",
        I
    )

    private val NICK = Regex(
        "^(?:hey\\s+)?(?:nemo[, ]+)?(?:please\\s+)?(?:call me|you can call me|address me as|my name is)\\s+([\\p{L}][\\p{L} ]{0,18})$",
        I
    )

    private val PERS = Regex(
        "\\b(?:be|act|talk|become|go|sound)\\s+(?:a bit |more |very )?(jovial|funny|cheerful|witty|sarcastic|hype|energetic|calm|gentle)\\b",
        I
    )

    private val MORE_EMO = Regex(
        "\\b(?:more|max|maximum|lots of|add more|use more)\\s+emojis?\\b|\\bemojis? (?:max|maximum)\\b",
        I
    )

    private val LESS_EMO = Regex(
        "\\b(?:less|fewer|no|stop)\\s+emojis?\\b",
        I
    )

    private val LANG = Regex(
        "\\b(?:speak|talk|reply|answer|respond)\\s+(?:to me\\s+)?in\\s+(english|tamil|hindi|tanglish)\\b",
        I
    )

    private val MUTE = Regex(
        "\\b(?:mute|be quiet|stop talking|voice off|voice replies off)\\b",
        I
    )

    private val UNMUTE = Regex(
        "\\b(?:unmute|voice on|voice replies on|start talking)\\b",
        I
    )

    private val SPEED = Regex(
        "\\bspeak (slower|faster|normal)\\b",
        I
    )

    private val SHORT = Regex(
        "\\b(?:short|brief)\\s+answers?\\b",
        I
    )

    private val LONG = Regex(
        "\\bdetailed\\s+answers?\\b",
        I
    )

    private val FMT = Regex(
        "\\banswers?\\s+(?:in|as)\\s+(pdf|picture|chat)\\b|\\b(no pdf|chat only)\\b",
        I
    )

    /*
     * Arattai message commands.
     *
     * Examples:
     * Send on Arattai saying Hello!
     * Share this on Arattai: I will join shortly.
     * Message on Arattai: Class starts at 6 PM.
     */
    private val ARATTAI_MESSAGE = Regex(
        "^(?:please\\s+)?(?:send|share|message)\\s+" +
            "(?:this\\s+)?(?:message\\s+)?" +
            "(?:on|via|using)\\s+arattai\\s*" +
            "(?:saying\\s+|that\\s+|:\\s*|,\\s*)?" +
            "(.+)$",
        I
    )

    private val ARATTAI_MESSAGE_ALT = Regex(
        "^(?:please\\s+)?(?:send|share)\\s+" +
            "(.+?)\\s+(?:on|via)\\s+arattai$",
        I
    )

    private fun set(
        c: Context,
        k: String,
        v: String
    ) {
        Cfg.p(c).edit()
            .putString(k, v)
            .apply()
    }

    /**
     * Opens Android's share panel with the prepared message.
     *
     * The user selects Arattai and chooses the recipient.
     * This does not automatically send a message.
     */
    private fun shareOnArattai(
        c: Context,
        message: String
    ): Pair<String, String> {

        val body = message.trim()

        if (body.isBlank()) {
            return "What message should I prepare?" to
                "Tell me the message."
        }

        return try {

            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            val chooser = Intent.createChooser(
                sendIntent,
                "Share message using Arattai"
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            c.startActivity(chooser)

            "# 💬 Message prepared\n" +
                "• Your message is ready to share.\n" +
                "• Select Arattai and choose the recipient.\n" +
                "• Review and send it in Arattai." to
                "Your message is ready. Choose Arattai to share it."

        } catch (_: Exception) {

            "I couldn't open the sharing panel. Please check that a compatible messaging app is installed." to
                "I couldn't open the sharing panel."
        }
    }

    /**
     * Handles Nemo settings and messaging commands.
     *
     * Returns:
     * Pair(displayText, spokenText)
     *
     * Returns null when the command belongs to another handler.
     */
    fun handle(
        c: Context,
        text: String
    ): Pair<String, String>? {

        val t = text.trim().trimEnd('.', '!')

        if (t.isBlank()) return null

        // Arattai sharing is checked before the settings length limit.
        ARATTAI_MESSAGE.find(t)?.let { match ->
            return shareOnArattai(
                c,
                match.groupValues[1]
            )
        }

        ARATTAI_MESSAGE_ALT.find(t)?.let { match ->
            return shareOnArattai(
                c,
                match.groupValues[1]
            )
        }

        if (t.length > 90 || t.endsWith("?")) {
            return null
        }

        val n = Cfg.get(c, "nick")

        // CHILL MODE
        if (CHILL_ON.containsMatchIn(t)) {

            set(c, "mode", "chill")

            return "# 😎 Chill mode ON\n" +
                "• Phew, nice work $n! 🎉 Break time\n" +
                "• I'm your fun buddy again 🤪 Ask me anything or just chat!" to
                "Chill mode on! Nice work $n. Break time!"
        }

        // STUDY MODE
        if (STUDY_ON.containsMatchIn(t)) {

            set(c, "mode", "study")

            val sub = SUBJ.find(t)?.value?.lowercase()

            val name = when {
                sub == null -> null
                sub.startsWith("phy") -> "Physics"
                sub.startsWith("chem") -> "Chemistry"
                else -> "Mathematics"
            }

            if (name != null) {
                set(c, "subject", name)
            }

            return (
                "# 📚 Study mode ON\n" +
                    "• Let's gooo $n! 🔥" +
                    (if (name != null) " Focus: **$name** ⚡" else "") +
                    "\n• Ask me anything, I will be strict but sweet 😄" +
                    "\n• Say **timer 45 min** for a focus timer ⏱️" +
                    "\n• Say **I'm done studying** when you want to chill 😎"
                ) to "Study mode on! Let's go $n!"
        }

        // NICKNAME
        NICK.matchEntire(t)?.let { m ->

            val name = m.groupValues[1].trim()

            if (
                name.lowercase() in setOf(
                    "later",
                    "back",
                    "tomorrow",
                    "now",
                    "tonight",
                    "soon",
                    "maybe",
                    "please",
                    "tomorrow morning"
                )
            ) {
                return null
            }

            set(c, "nick", name)

            return "# 😄 Done!\n" +
                "• I will call you **$name** from now on 🤝" to
                "Okay, I will call you $name!"
        }

        // PERSONALITY
        PERS.find(t)?.let { m ->

            val v = when (m.groupValues[1].lowercase()) {
                "witty", "sarcastic" -> "witty"
                "hype", "energetic" -> "hype"
                "calm", "gentle" -> "calm"
                else -> "jovial"
            }

            set(c, "persona", v)

            return "# 🎭 Personality changed\n" +
                "• I am now **$v** 😉" to
                "Okay, I am $v now!"
        }

        // MORE EMOJIS
        if (MORE_EMO.containsMatchIn(t)) {

            set(
                c,
                "emoji",
                if (Cfg.get(c, "emoji") == "few") "lots" else "max"
            )

            return "# 🤩 More emojis!\n" +
                "• Emoji level: **${Cfg.get(c, "emoji")}** 🎉🎉" to
                "More emojis it is!"
        }

        // FEWER EMOJIS
        if (LESS_EMO.containsMatchIn(t)) {

            set(c, "emoji", "few")

            return "# 🙂 Fewer emojis\n" +
                "• Emoji level: **few**" to
                "Okay, fewer emojis."
        }

        // LANGUAGE
        LANG.find(t)?.let { m ->

            val (code, nm) = when (
                m.groupValues[1].lowercase()
            ) {
                "tamil" -> "ta-IN" to "Tamil"
                "hindi" -> "hi-IN" to "Hindi"
                "tanglish" -> "tanglish" to "Tanglish"
                else -> "en-IN" to "English"
            }

            set(c, "lang", code)

            return "# 🗣️ Language changed\n" +
                "• Now speaking **$nm** 👍" to
                "Okay, now speaking $nm."
        }

        // UNMUTE
        if (UNMUTE.containsMatchIn(t)) {

            set(c, "sound", "on")

            return "# 🔊 Voice ON\n" +
                "• I can talk again 😄" to
                "I am back!"
        }

        // MUTE
        if (MUTE.containsMatchIn(t)) {

            set(c, "sound", "off")

            return "# 🔇 Voice OFF\n" +
                "• I will type only. Say **voice on** to hear me again 🤐" to
                ""
        }

        // VOICE SPEED
        SPEED.find(t)?.let { m ->

            val v = when (
                m.groupValues[1].lowercase()
            ) {
                "slower" -> "0.85"
                "faster" -> "1.2"
                else -> "1"
            }

            set(c, "vspeed", v)

            return "# 🎙️ Voice speed set\n" +
                "• **${m.groupValues[1].lowercase()}** ✅" to
                "Okay!"
        }

        // SHORT ANSWERS
        if (SHORT.containsMatchIn(t)) {

            set(c, "len", "under 80 words")

            return "# ✂️ Short answers\n" +
                "• Quick and snappy from now on ⚡" to
                "Short answers it is!"
        }

        // DETAILED ANSWERS
        if (LONG.containsMatchIn(t)) {

            set(
                c,
                "len",
                "detailed, step by step, up to 250 words"
            )

            return "# 📖 Detailed answers\n" +
                "• Step by step from now on 🧠" to
                "Detailed answers it is!"
        }

        // ANSWER FORMAT
        FMT.find(t)?.let { m ->

            val w = (
                m.groups[1]?.value
                    ?: m.groups[2]?.value
                    ?: ""
                ).lowercase()

            val v = when (w) {
                "pdf" -> "pdf"
                "picture" -> "picture"
                else -> "chat"
            }

            set(c, "format", v)

            return "# 📄 Answer format\n" +
                "• Answers will come as **$v** ✅" to
                "Okay!"
        }

        return null
    }
}
