package io.kortex.agents.tools

import io.kortex.tool.Tool
import io.kortex.tool.ToolResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Web search via DuckDuckGo Instant Answers API.
 * For production use, wire in a proper search API (SerpAPI, Brave, etc.)
 */
class WebSearchTool(
    private val serpApiKey: String? = null,
) : Tool() {
    override val name = "web_search"
    override val description = "Searches the web for current information. Input: a search query string."

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun execute(input: String): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            if (serpApiKey != null) {
                searchViaSerpApi(input)
            } else {
                searchViaDuckDuckGo(input)
            }
        }.getOrElse { error("Search failed: ${it.message}") }
    }

    private fun searchViaDuckDuckGo(query: String): ToolResult {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val request = Request.Builder()
            .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1")
            .header("User-Agent", "Kortex-Android/1.0")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return error("HTTP ${resp.code}")
            val body = resp.body?.string() ?: return error("Empty response")
            val j = JSONObject(body)
            val abstract_ = j.optString("Abstract")
            val answer = j.optString("Answer")
            val relatedTopics = j.optJSONArray("RelatedTopics")
            val result = buildString {
                if (answer.isNotBlank()) appendLine("Answer: $answer")
                if (abstract_.isNotBlank()) appendLine(abstract_)
                relatedTopics?.let { topics ->
                    appendLine("\nRelated:")
                    for (i in 0 until minOf(3, topics.length())) {
                        topics.optJSONObject(i)?.optString("Text")?.let { appendLine("- $it") }
                    }
                }
            }.trim()
            return if (result.isNotBlank()) success(result)
            else success("No direct answer found for: $query. Try rephrasing.")
        }
    }

    private fun searchViaSerpApi(query: String): ToolResult {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val url = "https://serpapi.com/search.json?q=$encoded&api_key=$serpApiKey&num=5"
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string() ?: return error("Empty response")
            val j = JSONObject(body)
            val results = j.optJSONArray("organic_results")
            val text = buildString {
                for (i in 0 until minOf(3, results?.length() ?: 0)) {
                    val r = results?.getJSONObject(i) ?: continue
                    appendLine("${r.optString("title")}: ${r.optString("snippet")}")
                }
            }.trim()
            return if (text.isNotBlank()) success(text) else error("No results found.")
        }
    }
}
