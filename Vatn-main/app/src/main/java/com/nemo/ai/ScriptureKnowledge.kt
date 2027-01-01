package com.nemo.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object ScriptureKnowledge {

    private const val HOME = "https://www.prapatti.com/stotras"

    private data class Category(
        val name: String,
        val url: String,
        val keywords: List<String>
    )

    private val categories = listOf(
        Category(
            "Divya Prabandham",
            "https://www.prapatti.com/categories/divyaprabandham",
            listOf("divya prabandham", "divyaprabandham", "4000 prabandham",
                "naalayira divya prabandham", "nalayira divya prabandham",
                "pasuram", "alwar", "azhwar")
        ),
        Category(
            "Desika Prabandham",
            "https://www.prapatti.com/categories/desikaprabandhamindex",
            listOf("desika prabandham", "desika", "vedanta desika",
                "desikan", "desika stotram", "desika stotra")
        ),
        Category(
            "Vedic Texts",
            "https://www.prapatti.com/categories/vedictexts",
            listOf("vedic text", "vedic texts", "vedam", "veda",
                "rig veda", "yajur veda", "sama veda", "atharva veda")
        ),
        Category(
            "Sahasranama Stotrams",
            "https://www.prapatti.com/categories/sahasranaamastotrams",
            listOf("sahasranamam", "sahasranama", "vishnu sahasranamam",
                "lalitha sahasranamam", "sahasranaama")
        ),
        Category(
            "Narayaneeyam",
            "https://www.prapatti.com/categories/naaraayaniiyam",
            listOf("narayaneeyam", "narayaniyam", "narayananeeyam")
        ),
        Category(
            "Koyil Thirumozhi",
            "https://www.prapatti.com/categories/koyilthirumozhi",
            listOf("koyil thirumozhi", "kovil thirumozhi",
                "koyilthirumozhi", "kovilthirumozhi")
        ),
        Category(
            "Koyil Thiruvaimozhi",
            "https://www.prapatti.com/categories/koyilthiruvaaimozhi",
            listOf("koyil thiruvaimozhi", "kovil thiruvaimozhi",
                "koyilthiruvaimozhi", "kovilthiruvaimozhi")
        )
    )

    /**
     * Call this from Nemo's existing ask(text) command handler.
     *
     * Returns true when the command is an "open scripture" request.
     * Website lookup and browser launch happen in the background.
     */
    fun handleOpenCommand(context: Context, userText: String): Boolean {
        val text = userText.trim()
        val lower = text.lowercase(Locale.ROOT)

        val isOpenCommand =
            lower.startsWith("open ") ||
            lower.startsWith("nemo open ") ||
            lower.startsWith("please open ") ||
            lower.startsWith("can you open ") ||
            lower.startsWith("could you open ")

        if (!isOpenCommand) return false

        val query = cleanQuery(text)
        if (query.isBlank()) return false

        val category = findCategory(query)

        Thread {
            val targetUrl = if (category != null) {
                findSpecificWorkUrl(category, query) ?: category.url
            } else {
                findSpecificWorkUrl(
                    Category("All scriptures", HOME, emptyList()),
                    query
                ) ?: HOME
            }

            Handler(Looper.getMainLooper()).post {
                openWebsite(context, targetUrl)
            }
        }.start()

        return true
    }

    private fun cleanQuery(text: String): String {
        return text
            .replace(
                Regex(
                    "^(nemo\\s+)?(please\\s+)?(can you\\s+|could you\\s+)?open\\s+",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(
                Regex("^(the|page for|website for)\\s+", RegexOption.IGNORE_CASE),
                ""
            )
            .replace(Regex("[?.!,]+$"), "")
            .trim()
    }

    private fun findCategory(query: String): Category? {
        val q = normalise(query)

        return categories
            .sortedByDescending { category ->
                category.keywords.maxOfOrNull { keyword ->
                    if (q.contains(normalise(keyword))) keyword.length else 0
                } ?: 0
            }
            .firstOrNull { category ->
                category.keywords.any { keyword ->
                    q.contains(normalise(keyword))
                }
            }
    }

    private fun findSpecificWorkUrl(
        category: Category,
        query: String
    ): String? {
        return try {
            val html = downloadPage(category.url) ?: return null
            val wanted = normalise(query)

            val anchorRegex = Regex(
                """(?is)<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>"""
            )

            for (match in anchorRegex.findAll(html)) {
                val href = match.groupValues[1].trim()
                val title = normalise(stripHtml(match.groupValues[2]))

                if (title.isBlank() || href.startsWith("#") ||
                    href.startsWith("javascript:", true)
                ) continue

                val titleMatches =
                    title == wanted ||
                    title.contains(wanted) ||
                    wanted.contains(title)

                if (titleMatches && href.startsWith("http", true)) {
                    return href
                }

                if (titleMatches && href.startsWith("/")) {
                    return "https://www.prapatti.com$href"
                }

                if (titleMatches) {
                    return URL(URL(category.url), href).toString()
                }
            }

            null
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadPage(address: String): String? {
        var connection: HttpURLConnection? = null

        return try {
            connection = URL(address).openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 7000
            connection.readTimeout = 7000
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Android; Nemo Scripture Helper)"
            )
            connection.setRequestProperty(
                "Accept",
                "text/html,application/xhtml+xml"
            )

            if (connection.responseCode !in 200..299) return null

            connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                it.readText().take(1_500_000)
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun stripHtml(value: String): String {
        return value
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalise(value: String): String {
        return value.lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun openWebsite(context: Context, address: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            // Browser unavailable: Nemo can still show the website address.
        }
    }
}
