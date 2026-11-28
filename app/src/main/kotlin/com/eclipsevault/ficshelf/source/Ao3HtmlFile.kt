package com.eclipsevault.ficshelf.source

import com.eclipsevault.ficshelf.library.PublicationContent
import com.eclipsevault.ficshelf.library.WorkMetadata
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.File
import java.util.Locale

internal data class ImportedWork(
    val reference: WorkReference,
    val metadata: WorkMetadata,
    val content: PublicationContent,
)

internal fun readAo3Html(file: File): ImportedWork {
    if (file.length() !in 1..DOWNLOAD_LIMIT) {
        throw SourceProblem("Choose an AO3 HTML download between 1 byte and 64 MB.")
    }
    verifyHtmlEnd(file)
    return parseAo3Html(Jsoup.parse(file, null, "https://archiveofourown.org"))
}

internal fun parseAo3Html(document: Document): ImportedWork {
    val preface = document.selectFirst("#preface") ?: invalidDownload()
    val reference = preface.select("p.message a[href]")
        .firstNotNullOfOrNull { WorkReference.parse(it.absUrl("href")) } ?: invalidDownload()
    val meta = preface.selectFirst("div.meta") ?: invalidDownload()
    val title = meta.selectFirst("h1")?.text()?.ifBlank { null } ?: invalidDownload()
    val byline = meta.selectFirst(".byline")
    val author = byline?.select("a")?.joinToString(", ") { it.text() }
        .orEmpty().ifBlank { byline?.text().orEmpty() }.ifBlank { "Anonymous" }
    val definitions = meta.select("dl.tags > dt").mapNotNull { key ->
        key.nextElementSibling()?.takeIf { it.tagName() == "dd" }?.let {
            key.text().trim().trimEnd(':').lowercase(Locale.ROOT) to it
        }
    }.toMap()
    fun field(vararg labels: String): Element? = labels.firstNotNullOfOrNull(definitions::get)
    fun tags(vararg labels: String) = field(*labels)?.select("a")?.map(Element::text).orEmpty()

    // AO3 renders chapter counts in a slash-separated form in its exported stats.
    val stats = field("stats")?.text().orEmpty()
    val counts = chapterCount.findAll(stats).lastOrNull()
        ?: definitions.values.asSequence().mapNotNull { chapterCount.findAll(it.text()).lastOrNull() }.lastOrNull()
        ?: throw SourceProblem("This AO3 file does not list its published chapter count.")
    val published = countValue(counts.groupValues[1])?.takeIf { it in 1L..Int.MAX_VALUE.toLong() }
        ?: throw SourceProblem("This AO3 file has an invalid published chapter count.")
    val total = countValue(counts.groupValues[2])?.takeIf { it in published..Int.MAX_VALUE.toLong() }
    val languageField = field("language")
    val language = languageField?.text().orEmpty()
    val languageTag = languageField?.attr("lang")
        ?.takeIf { it.matches(Regex("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*")) }
        ?: Locale.getISOLanguages().firstOrNull { code ->
            val locale = Locale.forLanguageTag(code)
            language.equals(locale.getDisplayLanguage(Locale.ENGLISH), ignoreCase = true) ||
                language.equals(locale.getDisplayLanguage(locale), ignoreCase = true)
        }
    val summary = meta.children().zipWithNext().firstOrNull { (label, content) ->
        label.text().trim().trimEnd(':').equals("summary", ignoreCase = true) && content.hasClass("userstuff")
    }?.second?.wholeText()?.trim().orEmpty()
    val metadata = WorkMetadata(
        title = title, author = author, summary = summary,
        fandoms = tags("fandom", "fandoms"), relationships = tags("relationship", "relationships"),
        characters = tags("character", "characters"), tags = tags("additional tag", "additional tags", "freeform"),
        rating = field("rating")?.text().orEmpty(),
        warnings = tags("archive warning", "archive warnings", "warning", "warnings"),
        language = language, languageCode = languageTag ?: "und",
        published = publishedDate.find(stats)?.groupValues?.get(1).orEmpty(),
        updated = updatedDate.find(stats)?.groupValues?.get(1).orEmpty(),
        words = words.find(stats)?.groupValues?.get(1)?.let(::countValue) ?: 0L,
        publishedChapters = published.toInt(), totalChapters = total?.toInt(),
        series = tags("series")
    )
    val preview = WorkPreview(reference, metadata, null, emptyList(), adultConsent = false)
    return ImportedWork(reference, metadata, parseDownload(document, preview))
}

private val chapterCount = Regex("""([0-9]+(?:[,\u00a0\u202f][0-9]{3})*)\s*/\s*(\?|[0-9]+(?:[,\u00a0\u202f][0-9]{3})*)""")
private val publishedDate = Regex("""\bPublished:\s*(\d{4}-\d{2}-\d{2})""", RegexOption.IGNORE_CASE)
private val updatedDate = Regex("""\b(?:Updated|Completed):\s*(\d{4}-\d{2}-\d{2})""", RegexOption.IGNORE_CASE)
private val words = Regex("""\bWords:\s*([0-9]+(?:[,\u00a0\u202f][0-9]{3})*)""", RegexOption.IGNORE_CASE)

private fun countValue(value: String): Long? = value.filter { it in '0'..'9' }.toLongOrNull()

private fun invalidDownload(): Nothing =
    throw SourceProblem("Choose an official AO3 HTML download from the work’s Download menu.")
