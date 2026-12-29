
package com.nemo.ai

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.util.Locale

/**
 * Nemo 4.0 App Launcher
 *
 * Opens installed Android applications using:
 * - App launcher labels
 * - Alternative app names
 * - Known package identifiers
 * - Natural-language commands
 */
object AppLauncher {

    private val aliases = mapOf(
        "arattai" to listOf(
            "Arattai",
            "Zoho Arattai"
        ),

        "meet" to listOf(
            "Google Meet",
            "Meet"
        ),

        "google meet" to listOf(
            "Google Meet",
            "Meet"
        ),

        "zoom" to listOf(
            "Zoom",
            "ZOOM Cloud Meetings"
        ),

        "youtube" to listOf(
            "YouTube"
        ),

        "chrome" to listOf(
            "Chrome",
            "Google Chrome"
        ),

        "gmail" to listOf(
            "Gmail"
        ),

        "whatsapp" to listOf(
            "WhatsApp"
        ),

        "settings" to listOf(
            "Settings"
        ),

        "camera" to listOf(
            "Camera"
        ),

        "gallery" to listOf(
            "Gallery",
            "Photos"
        ),

        "photos" to listOf(
            "Google Photos",
            "Photos"
        ),

        "play store" to listOf(
            "Google Play Store",
            "Play Store"
        ),

        "maps" to listOf(
            "Google Maps",
            "Maps"
        ),

        "calculator" to listOf(
            "Calculator"
        ),

        "calendar" to listOf(
            "Google Calendar",
            "Calendar"
        ),

        "drive" to listOf(
            "Google Drive",
            "Drive"
        ),

        "classroom" to listOf(
            "Google Classroom",
            "Classroom"
        ),

        "telegram" to listOf(
            "Telegram"
        ),

        "instagram" to listOf(
            "Instagram"
        ),

        "spotify" to listOf(
            "Spotify"
        ),

        "vedantu" to listOf(
            "Vedantu"
        )
    )

    /**
     * Known package identifiers.
     * Android package visibility rules may require matching
     * entries in AndroidManifest.xml under <queries>.
     */
    private val knownPackages = mapOf(
        "arattai" to listOf(
            "com.zoho.arattai"
        ),

        "meet" to listOf(
            "com.google.android.apps.meetings",
            "com.google.android.apps.tachyon"
        ),

        "google meet" to listOf(
            "com.google.android.apps.meetings",
            "com.google.android.apps.tachyon"
        ),

        "zoom" to listOf(
            "us.zoom.videomeetings"
        ),

        "youtube" to listOf(
            "com.google.android.youtube"
        ),

        "chrome" to listOf(
            "com.android.chrome"
        ),

        "gmail" to listOf(
            "com.google.android.gm"
        ),

        "whatsapp" to listOf(
            "com.whatsapp"
        ),

        "play store" to listOf(
            "com.android.vending"
        ),

        "maps" to listOf(
            "com.google.android.apps.maps"
        ),

        "calendar" to listOf(
            "com.google.android.calendar"
        ),

        "drive" to listOf(
            "com.google.android.apps.docs"
        ),

        "classroom" to listOf(
            "com.google.android.apps.classroom"
        ),

        "telegram" to listOf(
            "org.telegram.messenger"
        ),

        "instagram" to listOf(
            "com.instagram.android"
        ),

        "spotify" to listOf(
            "com.spotify.music"
        )
    )

    private fun cleanName(value: String): String {

        return value.trim()
            .replace(
                Regex(
                    "^(?:hey\\s+)?nemo[,:]?\\s*",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(
                Regex(
                    "^(?:please\\s+)?(?:the|my)\\s+",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(
                Regex(
                    "\\s+please[.!?]*$",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(
                Regex("[.!?]+$"),
                ""
            )
            .trim()
    }

    private fun normalize(value: String): String {
        return value.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Returns launcher applications visible to this app.
     */
    private fun getLauncherApps(
        context: Context
    ): List<android.content.pm.ResolveInfo> {

        val pm = context.packageManager

        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        return try {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(
                intent,
                PackageManager.MATCH_DEFAULT_ONLY
            )
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Opens an app using its package identifier.
     */
    private fun openPackage(
        context: Context,
        packageName: String
    ): String? {

        return try {

            val intent =
                context.packageManager
                    .getLaunchIntentForPackage(packageName)
                    ?: return null

            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            context.startActivity(intent)

            val appName = try {
                val appInfo =
                    context.packageManager.getApplicationInfo(
                        packageName,
                        0
                    )

                context.packageManager
                    .getApplicationLabel(appInfo)
                    .toString()

            } catch (_: Exception) {
                packageName
            }

            "Opening $appName."

        } catch (_: Exception) {
            null
        }
    }

    /**
     * Main app-opening function.
     */
    fun openApp(
        context: Context,
        appName: String
    ): String {

        val name = cleanName(appName)

        if (name.isBlank()) {
            return "Which app should I open?"
        }

        val normalizedName = normalize(name)

        val pm = context.packageManager

        // 1. Try known package identifiers.
        val packageNames =
            knownPackages[normalizedName] ?: emptyList()

        for (packageName in packageNames) {

            val result = openPackage(
                context,
                packageName
            )

            if (result != null) {
                return result
            }
        }

        // 2. Build alternative names.
        val searchNames = mutableListOf(name)

        aliases[normalizedName]?.let {
            searchNames.addAll(it)
        }

        // 3. Search launcher applications.
        val candidates = getLauncherApps(context)

        if (candidates.isEmpty()) {
            return "I couldn't access the available app list. Please check Nemo's app visibility permissions."
        }

        data class AppMatch(
            val label: String,
            val packageName: String,
            val score: Int
        )

        val matches = candidates.mapNotNull { info ->

            try {

                val appInfo = info.activityInfo.applicationInfo

                val label = pm.getApplicationLabel(appInfo)
                    .toString()

                val appNameNormalized = normalize(label)

                val bestScore = searchNames.mapNotNull { search ->

                    val target = normalize(search)

                    when {
                        appNameNormalized == target -> 100

                        appNameNormalized.startsWith(target) -> 80

                        appNameNormalized.contains(target) -> 60

                        target.contains(appNameNormalized) &&
                            appNameNormalized.length >= 3 -> 40

                        else -> null
                    }

                }.maxOrNull() ?: return@mapNotNull null

                AppMatch(
                    label = label,
                    packageName = info.activityInfo.packageName,
                    score = bestScore
                )

            } catch (_: Exception) {
                null
            }
        }

        val match = matches
            .sortedByDescending { it.score }
            .firstOrNull()
            ?: return "I couldn't find $name among the apps available to Nemo."

        // 4. Open the selected application.
        val result = openPackage(
            context,
            match.packageName
        )

        return result
            ?: "I found ${match.label}, but Android couldn't open it. Please check whether the app is installed and enabled."
    }

    /**
     * Detects natural-language app-opening commands.
     *
     * Examples:
     * Nemo, open Arattai
     * Open Google Meet
     * Please launch Zoom
     * Start YouTube
     */
    fun handleCommand(
        context: Context,
        text: String
    ): String? {

        val command = text.trim()

        val patterns = listOf(

            Regex(
                "^(?:(?:hey|hi)\\s+)?(?:nemo[,:]?\\s*)?(?:please\\s+)?(?:open|launch|start)\\s+(.+?)\\s*[.!?]*$",
                RegexOption.IGNORE_CASE
            ),

            Regex(
                "^(?:(?:hey|hi)\\s+)?(?:nemo[,:]?\\s*)?can you open\\s+(.+?)\\s*[.!?]*$",
                RegexOption.IGNORE_CASE
            ),

            Regex(
                "^(?:(?:hey|hi)\\s+)?(?:nemo[,:]?\\s*)?open my\\s+(.+?)\\s*[.!?]*$",
                RegexOption.IGNORE_CASE
            )
        )

        val match = patterns.firstNotNullOfOrNull {
            it.find(command)
        } ?: return null

        val requestedApp = cleanName(
            match.groupValues[1]
        )

        if (requestedApp.isBlank()) {
            return "Which app should I open?"
        }

        return openApp(
            context,
            requestedApp
        )
    }
}
