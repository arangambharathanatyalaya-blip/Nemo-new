
package com.nemo.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

object DivyaPrabandhamKnowledge {

    private const val DATA_URL =
        "https://raw.githubusercontent.com/indic-corpora/sentamizh-corpus/main/data/processed/Divya_Prabandham_All.json"

    private const val CACHE_FILE = "divya_prabandham_cache.json"
    private const val CACHE_VALIDITY = 30L * 24 * 60 * 60 * 1000

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    data class Passage(
        val id: String,
        val work: String,
        val number: String,
        val tamil: String,
        val modernTamil: String,
        val english: String,
        val sourceUrl: String
    )

    data class SearchResult(
        val passages: List<Passage>,
        val message: String,
        val fromCache: Boolean
    )

    fun search(
        context: Context,
        query: String,
        limit: Int = 5,
        callback: (SearchResult) -> Unit
    ) {
        if (query.isBlank()) {
            callback(
                SearchResult(
                    emptyList(),
                    "Please provide a scripture name, pasuram or verse number.",
                    false
                )
            )
            return
        }

        val appContext = context.applicationContext

        executor.execute {
            try {
                val cache = File(appContext.cacheDir, CACHE_FILE)

                var fromCache = false

                val raw = if (
                    cache.exists() &&
                    System.currentTimeMillis() - cache.lastModified() <
                    CACHE_VALIDITY
                ) {
                    fromCache = true
                    cache.readText(Charsets.UTF_8)
                } else {
                    try {
                        val downloaded = download(DATA_URL)
                        cache.writeText(downloaded, Charsets.UTF_8)
                        downloaded
                    } catch (e: Exception) {
                        if (cache.exists()) {
                            fromCache = true
                            cache.readText(Charsets.UTF_8)
                        } else {
                            throw e
                        }
                    }
                }

                val passages = parseDataset(raw)
                val matches = findMatches(query, passages, limit)

                val message = when {
                    matches.isNotEmpty() ->
                        "Found ${matches.size} matching passage(s)."

                    else ->
                        "No matching passage was found in the available indexed text."
                }

                mainHandler.post {
                    callback(
                        SearchResult(
                            matches,
                            message,
                            fromCache
                        )
                    )
                }

            } catch (e: Exception) {
                mainHandler.post {
                    callback(
                        SearchResult(
                            emptyList(),
                            "Scripture library unavailable: ${e.message ?: "Unknown error"}",
                            false
                        )
                    )
                }
            }
        }
    }

    private fun download(address: String): String {
        var connection: HttpURLConnection? = null

        try {
            connection =
                URL(address).openConnection() as HttpURLConnection

            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 20000

            connection.setRequestProperty(
                "User-Agent",
                "Nemo-Scripture-Knowledge/1.0"
            )

            connection.setRequestProperty(
                "Accept",
                "application/json"
            )

            if (connection.responseCode !in 200..299) {
                throw Exception("Download failed: HTTP ${connection.responseCode}")
            }

            return connection.inputStream.bufferedReader(
                Charsets.UTF_8
            ).use {
                it.readText()
            }

        } finally {
            connection?.disconnect()
        }
    }

    private fun parseDataset(raw: String): List<Passage> {

        val array = try {
            JSONArray(raw)
        } catch (_: Exception) {
            val root = JSONObject(raw)

            val possibleKeys = listOf(
                "data",
                "records",
                "verses",
                "items"
            )

            var found: JSONArray? = null

            for (key in possibleKeys) {
                val candidate = root.optJSONArray(key)
                if (candidate != null) {
                    found = candidate
                    break
                }
            }

            found ?: throw Exception(
                "Unrecognised scripture dataset format."
            )
        }

        val results = mutableListOf<Passage>()

        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue

            val tamil = firstValue(
                item,
                "classical_tamil",
                "tamil",
                "text",
                "verse"
            )

            if (tamil.isBlank()) continue

            results.add(
                Passage(
                    id = firstValue(
                        item,
                        "verse_id",
                        "id"
                    ),
                    work = firstValue(
                        item,
                        "source_text",
                        "work",
                        "title"
                    ),
                    number = firstValue(
                        item,
                        "verse_number",
                        "number",
                        "pasuram_number"
                    ),
                    tamil = tamil,
                    modernTamil = firstValue(
                        item,
                        "modern_tamil"
                    ),
                    english = firstValue(
                        item,
                        "english",
                        "translation"
                    ),
                    sourceUrl = firstValue(
                        item,
                        "source_url"
                    )
                )
            )
        }

        return results
    }

    private fun firstValue(
        item: JSONObject,
        vararg keys: String
    ): String {
        for (key in keys) {
            val value = item.optString(key, "")
            if (value.isNotBlank() && value != "null") {
                return value.trim()
            }
        }

        return ""
    }

    private fun findMatches(
        query: String,
        passages: List<Passage>,
        limit: Int
    ): List<Passage> {

        val normalQuery = normalise(query)

        val terms = normalQuery
            .split(" ")
            .filter { it.length > 1 }

        if (terms.isEmpty()) return emptyList()

        return passages.mapNotNull { passage ->

            val searchable = normalise(
                "${passage.id} ${passage.work} " +
                "${passage.number} ${passage.tamil} " +
                "${passage.modernTamil} ${passage.english}"
            )

            var score = 0

            if (searchable.contains(normalQuery)) {
                score += 100
            }

            for (term in terms) {
                if (searchable.contains(term)) {
                    score += 10
                }
            }

            if (score > 0) {
                Pair(passage, score)
            } else {
                null
            }

        }.sortedByDescending {
            it.second
        }.take(limit.coerceIn(1, 20)).map {
            it.first
        }
    }

    private fun normalise(value: String): String {
        return value
            .lowercase(Locale.ROOT)
            .replace(Regex("[\\p{Punct}\\p{Z}\\s]+"), " ")
            .trim()
    }

    fun formatResults(result: SearchResult): String {

        if (result.passages.isEmpty()) {
            return result.message
        }

        val output = StringBuilder()

        output.appendLine("Divya Prabandham search results")
        output.appendLine(result.message)
        output.appendLine()

        for ((index, passage) in result.passages.withIndex()) {

            output.appendLine("${index + 1}. ${passage.work}")
            output.appendLine("Reference: ${passage.id}")
            output.appendLine("Verse number: ${passage.number}")
            output.appendLine()

            output.appendLine("Original Tamil:")
            output.appendLine(passage.tamil)
            output.appendLine()

            if (passage.modernTamil.isNotBlank()) {
                output.appendLine("Modern Tamil:")
                output.appendLine(passage.modernTamil)
                output.appendLine()
            }

            if (passage.english.isNotBlank()) {
                output.appendLine("English:")
                output.appendLine(passage.english)
                output.appendLine()
            }

            if (passage.sourceUrl.isNotBlank()) {
                output.appendLine("Source: ${passage.sourceUrl}")
            }

            output.appendLine("--------------------------------")
        }

        output.appendLine(
            "Dataset: Sentamizh Corpus, Divya Prabandham collection."
        )

        return output.toString()
    }
}
