package com.eclipsevault.ficshelf.library

import org.json.JSONArray
import org.json.JSONObject

internal data class Chapter(val key: String, val title: String) {
    val href get() = "chapter-$key.xhtml"
}

internal data class WorkMetadata(
    val title: String,
    val author: String,
    val summary: String = "",
    val fandoms: List<String> = emptyList(),
    val relationships: List<String> = emptyList(),
    val characters: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val rating: String = "",
    val warnings: List<String> = emptyList(),
    val language: String = "",
    val languageCode: String = "und",
    val published: String = "",
    val updated: String = "",
    val words: Long = 0,
    val publishedChapters: Int,
    val totalChapters: Int? = null,
    val series: List<String> = emptyList(),
) {
    val isComplete get() = totalChapters != null && publishedChapters == totalChapters

    fun toJson(): String = JSONObject()
        .put("title", title).put("author", author).put("summary", summary)
        .put("fandoms", JSONArray(fandoms)).put("relationships", JSONArray(relationships))
        .put("characters", JSONArray(characters)).put("tags", JSONArray(tags))
        .put("rating", rating).put("warnings", JSONArray(warnings))
        .put("language", language).put("languageCode", languageCode)
        .put("published", published).put("updated", updated).put("words", words)
        .put("publishedChapters", publishedChapters).put("totalChapters", totalChapters ?: JSONObject.NULL)
        .put("series", JSONArray(series)).toString()

    companion object {
        fun fromJson(raw: String): WorkMetadata = JSONObject(raw).run {
            WorkMetadata(
                title = getString("title"), author = getString("author"), summary = optString("summary"),
                fandoms = strings("fandoms"), relationships = strings("relationships"),
                characters = strings("characters"), tags = strings("tags"), rating = optString("rating"),
                warnings = strings("warnings"), language = optString("language"),
                languageCode = optString("languageCode", "und"), published = optString("published"),
                updated = optString("updated"), words = optLong("words"),
                publishedChapters = getInt("publishedChapters"),
                totalChapters = if (isNull("totalChapters")) null else optInt("totalChapters"),
                series = strings("series")
            )
        }

        private fun JSONObject.strings(key: String): List<String> {
            val items = optJSONArray(key) ?: return emptyList()
            return List(items.length()) { items.getString(it) }
        }
    }
}

internal data class ChapterContent(val chapter: Chapter, val html: String)

internal data class PublicationContent(
    val chapters: List<ChapterContent>,
    val introduction: String = "",
    val endNotes: String = "",
)

internal fun encodeChapters(chapters: List<Chapter>): String =
    JSONArray(chapters.map { JSONObject().put("key", it.key).put("title", it.title) }).toString()

internal fun decodeChapters(raw: String): List<Chapter> = JSONArray(raw).run {
    List(length()) { index -> getJSONObject(index).run { Chapter(getString("key"), getString("title")) } }
}
