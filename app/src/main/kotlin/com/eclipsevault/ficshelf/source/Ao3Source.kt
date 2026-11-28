package com.eclipsevault.ficshelf.source

import com.eclipsevault.ficshelf.library.Chapter
import com.eclipsevault.ficshelf.library.ChapterContent
import com.eclipsevault.ficshelf.library.PublicationContent
import com.eclipsevault.ficshelf.library.WorkMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.safety.Safelist
import java.io.File
import java.io.IOException
import java.net.CookieManager
import java.net.HttpCookie
import java.net.URI
import javax.net.ssl.HttpsURLConnection

private const val HOST = "archiveofourown.org"
private const val ROOT = "https://$HOST"
private const val PREVIEW_LIMIT = 8L * 1024 * 1024
internal const val DOWNLOAD_LIMIT = 64L * 1024 * 1024

internal data class WorkReference(val workId: String) {
    val id get() = "ao3:$workId"
    val url get() = "$ROOT/works/$workId"

    companion object {
        private val path = Regex("""/works/([1-9][0-9]{0,17})(?:/chapters/[0-9]+)?/?""")

        fun parse(input: String): WorkReference? {
            val candidate = input.trim()
            val url = runCatching {
                URI(if ("://" in candidate) candidate else "https://$candidate")
            }.getOrNull() ?: return null
            if (url.scheme?.lowercase() !in setOf("https", "http") ||
                url.host?.lowercase() !in setOf(HOST, "www.$HOST") || url.userInfo != null ||
                url.port !in setOf(-1, 80, 443)
            ) return null
            val match = path.matchEntire(url.path.orEmpty()) ?: return null
            return WorkReference(match.groupValues[1])
        }
    }
}

internal data class WorkPreview(
    val reference: WorkReference,
    val metadata: WorkMetadata,
    val assetUrl: String?,
    val chapterKeys: List<String>,
    val adultConsent: Boolean,
)

internal class AdultPrompt private constructor(val reference: WorkReference, val url: URI) {
    companion object {
        fun fromLink(reference: WorkReference, link: String): AdultPrompt? {
            val target = runCatching { URI(link) }.getOrNull() ?: return null
            if (!isAo3(target) || WorkReference.parse(target.toString()) != reference) return null
            if (target.rawQuery.orEmpty().split('&').none { it == "view_adult=true" }) return null
            return AdultPrompt(reference, target)
        }
    }
}

internal class SourceProblem(
    message: String,
    val adultPrompt: AdultPrompt? = null,
    val retryAt: Long? = null,
    val temporary: Boolean = false,
) : IOException(message)

internal class Ao3Source(private val limits: Ao3AccessPolicy) {
    suspend fun preview(reference: WorkReference, adultPrompt: AdultPrompt? = null): WorkPreview =
        withContext(Dispatchers.IO) {
            require(adultPrompt == null || adultPrompt.reference == reference)
            val uri = adultPrompt?.url ?: URI(reference.url)
            val doc = readPage(uri, reference, consent = adultPrompt != null)
            parsePreview(doc, reference, adultPrompt != null)
        }

    suspend fun browse(query: BrowseRequest): BrowseResults = withContext(Dispatchers.IO) {
        parseBrowseResults(readPage(query.url()), query)
    }

    private suspend fun readPage(uri: URI, reference: WorkReference? = null, consent: Boolean = false): Document =
        request(uri, reference, consent = consent) { response, signal ->
            if (response.contentLengthLong > PREVIEW_LIMIT) throw SourceProblem("This AO3 page is too large.")
            val buffer = java.io.ByteArrayOutputStream()
            response.inputStream.use { input ->
                val bytes = ByteArray(32 * 1024)
                while (true) {
                    signal()
                    val read = input.read(bytes)
                    if (read < 0) break
                    if (buffer.size() + read > PREVIEW_LIMIT) throw SourceProblem("This AO3 page is too large.")
                    buffer.write(bytes, 0, read)
                }
            }
            buffer.toByteArray().inputStream().use { Jsoup.parse(it, null, response.url.toString()) }
        }

    suspend fun download(
        preview: WorkPreview,
        destination: File,
        progress: suspend (Long, Long) -> Unit,
    ): PublicationContent = withContext(Dispatchers.IO) {
        val url = preview.assetUrl?.let(::URI) ?: throw SourceProblem("AO3 has no HTML download for this work.")
        if (!isDownload(url, preview.reference)) throw SourceProblem("The supplied download link is unavailable.")
        request(url, preview.reference, download = true) { response, signal ->
            val total = response.contentLengthLong
            if (total > DOWNLOAD_LIMIT) throw SourceProblem("This work exceeds FicShelf’s 64 MB download limit.")
            if (destination.parentFile?.usableSpace?.let { it < maxOf(total, 1_000_000L) * 2 } == true) {
                throw SourceProblem("There is not enough storage for this story.")
            }

            destination.outputStream().buffered().use { output ->
                response.inputStream.buffered().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var received = 0L
                    var reported = -256_000L
                    while (true) {
                        signal()
                        val count = input.read(buffer)
                        if (count == -1) break
                        received += count
                        if (received > DOWNLOAD_LIMIT) throw SourceProblem("This work exceeds FicShelf’s 64 MB download limit.")
                        output.write(buffer, 0, count)
                        if (received - reported >= 256_000) {
                            progress(received, total.coerceAtLeast(0))
                            reported = received
                        }
                    }
                    if (total > 0 && received != total) throw SourceProblem("The download ended before the work was complete.", temporary = true)
                    progress(received, total.coerceAtLeast(0))
                }
            }
        }
        verifyHtmlEnd(destination)
        parseDownload(Jsoup.parse(destination, null, preview.reference.url), preview)
    }

    private suspend fun <T> request(
        first: URI,
        reference: WorkReference?,
        download: Boolean = false,
        consent: Boolean = false,
        consume: suspend (HttpsURLConnection, () -> Unit) -> T,
    ): T = limits.request network@{
        var current = first
        val cookies = if (consent) CookieManager() else null
        val context = kotlin.coroutines.coroutineContext
        repeat(5) {
            context.ensureActive()
            val officialDownload = download && reference != null && isDownload(current, reference)
            if (!isAo3(current) && !officialDownload) {
                throw SourceProblem("AO3 redirected to a different website.")
            }
            if (current.path.orEmpty().startsWith("/users/login")) {
                throw SourceProblem("This work requires an AO3 login. Open the work in your browser.")
            }
            if (download && !officialDownload) {
                throw SourceProblem("AO3 returned a work page instead of a downloadable file.")
            }
            if (reference == null && current.path.trimEnd('/') !in setOf("/works", "/works/search")) {
                throw SourceProblem("AO3 redirected away from its public works listing.")
            }
            if (reference != null && !download && WorkReference.parse(current.toString()) != reference) {
                throw SourceProblem("AO3 redirected away from the requested work.")
            }
            if (!consent && reference != null) {
                AdultPrompt.fromLink(reference, current.toString())?.let { prompt ->
                    throw SourceProblem("AO3 asks you to confirm that you want to view adult content.", adultPrompt = prompt)
                }
            }
            val response = (current.toURL().openConnection() as HttpsURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 25_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "text/html, application/xhtml+xml")
                setRequestProperty("User-Agent", "FicShelf Android")
                setRequestProperty("Accept-Encoding", "identity")
                cookies?.get(current, emptyMap())?.get("Cookie")?.takeIf { it.isNotEmpty() }?.let {
                    setRequestProperty("Cookie", it.joinToString("; "))
                }
            }
            try {
                when (val code = response.responseCode) {
                    200 -> {
                        limits.received()
                        return@network consume(response) { context.ensureActive() }
                    }
                    301, 302, 303, 307, 308 -> {
                        cookies?.put(current, adultCookies(response.headerFields))
                        val location = response.getHeaderField("Location")
                            ?: throw SourceProblem("AO3 returned an incomplete redirect.")
                        current = current.resolve(location)
                    }
                    401, 403 -> throw SourceProblem("AO3 restricted access. Open AO3 in your browser to check access.")
                    404, 410 -> throw SourceProblem("This work is unavailable on AO3.")
                    429 -> throw limits.limited(response.getHeaderField("Retry-After"), response.getHeaderField("Date"))
                    503 -> {
                        val retry = response.getHeaderField("Retry-After")
                        if (!retry.isNullOrBlank()) throw limits.limited(retry, response.getHeaderField("Date"), unavailable = true)
                        throw SourceProblem("AO3 is temporarily unavailable. Try again later.", temporary = true)
                    }
                    in 500..599 -> throw SourceProblem("AO3 is temporarily unavailable. Try again later.", temporary = true)
                    else -> throw SourceProblem("AO3 returned an unexpected response ($code).")
                }
            } finally {
                response.disconnect()
            }
        }
        throw SourceProblem("AO3 redirected too many times.")
    }
}

private fun adultCookies(headers: Map<String?, List<String>>): Map<String, List<String>> {
    val cookies = headers.entries.filter { it.key.equals("Set-Cookie", ignoreCase = true) }.flatMap { it.value }
        .filter { header -> runCatching { HttpCookie.parse(header).singleOrNull()?.name == "view_adult" }.getOrDefault(false) }
    return mapOf("Set-Cookie" to cookies)
}

internal fun verifyHtmlEnd(file: File) {
    java.io.RandomAccessFile(file, "r").use { downloaded ->
        val tail = ByteArray(minOf(downloaded.length(), 4096L).toInt())
        downloaded.seek(downloaded.length() - tail.size)
        downloaded.readFully(tail)
        if (!tail.toString(Charsets.UTF_8).contains("</html>", ignoreCase = true)) {
            throw SourceProblem("The HTML ended before the work was complete.", temporary = true)
        }
    }
}

private fun isAo3(uri: URI): Boolean =
    uri.scheme.equals("https", true) && uri.host?.lowercase() in setOf(HOST, "www.$HOST") &&
        uri.userInfo == null && uri.port in setOf(-1, 443)

private fun isDownload(uri: URI, reference: WorkReference): Boolean =
    (isAo3(uri) || (uri.scheme.equals("https", true) && uri.host.equals("download.$HOST", true) &&
        uri.userInfo == null && uri.port in setOf(-1, 443))) && uri.path.orEmpty().startsWith("/downloads/${reference.workId}/") &&
        uri.path.orEmpty().endsWith(".html", ignoreCase = true)

internal fun parsePreview(doc: Document, reference: WorkReference, adultConsent: Boolean): WorkPreview {
    if (doc.selectFirst("#workskin h2.title, .preface h2.title") == null) {
        val prompt = doc.select("a[href*=view_adult]").firstNotNullOfOrNull {
            AdultPrompt.fromLink(reference, it.absUrl("href"))
        }
        if (prompt != null) {
            if (adultConsent) throw SourceProblem("AO3 is still asking for confirmation. Open the work in your browser to continue.")
            throw SourceProblem("AO3 asks you to confirm that you want to view adult content.", adultPrompt = prompt)
        }
    }
    val pageTitle = doc.selectFirst("#workskin h2.title, .preface h2.title")?.text()?.trim().orEmpty()
    if (pageTitle.isBlank()) {
        throw SourceProblem("AO3 did not return a public work page. It may require login or an access check.")
    }

    val meta = doc.selectFirst("dl.work.meta, dl.work.meta.group, dl.meta")
        ?: throw SourceProblem("AO3 did not return the work’s metadata.")
    fun field(css: String) = meta.selectFirst(css)?.text().orEmpty()
    fun tags(css: String) = meta.select(css).map(Element::text).filter(String::isNotBlank)
    val chapterText = field("dd.chapters").split("/", limit = 2)
    val published = chapterText.first().trim().toIntOrNull()?.takeIf { it > 0 }
        ?: throw SourceProblem("AO3 did not report the number of published chapters.")
    val total = chapterText.getOrNull(1)?.trim()?.toIntOrNull()
    val author = doc.select("#workskin .byline a[rel=author], .preface .byline a[rel=author]")
        .joinToString(", ") { it.text() }.ifBlank {
            doc.selectFirst("#workskin .byline, .preface .byline")?.text()?.trim().orEmpty().ifBlank { "Anonymous" }
        }
    val keys = doc.select("#chapter_index select option, select#selected_id option")
        .map { it.attr("value") }.filter { it.matches(Regex("[0-9]+")) }.distinct()
        .takeIf { it.size == published }.orEmpty()
    val asset = doc.select("a[href*=/downloads/]").firstNotNullOfOrNull { anchor ->
        runCatching { URI(anchor.absUrl("href")) }.getOrNull()?.takeIf { isDownload(it, reference) }
    }
    val language = meta.selectFirst("dd.language")
    val metadata = WorkMetadata(
        title = pageTitle,
        author = author,
        summary = doc.selectFirst("#workskin .preface .summary .userstuff, .preface .summary blockquote")
            ?.wholeText()?.trim().orEmpty(),
        fandoms = tags("dd.fandom a.tag"),
        relationships = tags("dd.relationship a.tag"),
        characters = tags("dd.character a.tag"),
        tags = tags("dd.freeform a.tag"),
        rating = field("dd.rating"),
        warnings = tags("dd.warning a.tag"),
        language = language?.text().orEmpty(),
        languageCode = language?.attr("lang")?.takeIf { it.matches(Regex("[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*")) }.orEmpty().ifBlank { "und" },
        published = field("dd.published"),
        updated = field("dd.status"),
        words = field("dd.words").filter(Char::isDigit).toLongOrNull() ?: 0L,
        publishedChapters = published,
        totalChapters = total,
        series = tags("dd.series a[href*=/series/]"),
    )
    return WorkPreview(reference, metadata, asset?.toString(), keys, adultConsent)
}

internal fun parseDownload(document: Document, preview: WorkPreview): PublicationContent {
    val preface = document.selectFirst("#preface")
        ?: throw SourceProblem("AO3 did not return a complete HTML download.")
    if (preface.select("a[href]").none { WorkReference.parse(it.absUrl("href")) == preview.reference }) {
        throw SourceProblem("The downloaded HTML does not match the requested work.")
    }
    val chapters = document.selectFirst("#chapters")
        ?: throw SourceProblem("The download does not contain any chapters.")
    val afterwordSection = document.selectFirst("#afterword")
        ?: throw SourceProblem("The AO3 download is missing its end section.", temporary = true)
    val pieces = chapters.children()
    val content = mutableListOf<ChapterContent>()
    var preceding: Element? = null

    for ((index, part) in pieces.withIndex()) {
        if (part.hasClass("meta") && part.hasClass("group")) {
            preceding = part
            continue
        }
        if (!part.hasClass("userstuff")) continue
        val number = content.size + 1
        val title = preceding?.selectFirst("h2.heading")?.text()
            ?: if (preview.metadata.publishedChapters == 1) preview.metadata.title else "Chapter $number"
        val key = preview.chapterKeys.getOrNull(number - 1) ?: "position$number"
        val notes = pieces.getOrNull(index + 1)?.takeIf { it.id() == "endnotes$number" }
        val body = buildString {
            preceding?.children()?.filterNot { it.tagName() == "h2" || it.hasClass("endnote-link") }
                ?.forEach { append(it.outerHtml()) }
            append(part.html())
            notes?.let { append(it.outerHtml()) }
        }
        if (part.text().isBlank() && part.select("img, svg, audio, video, iframe, hr").isEmpty()) {
            throw SourceProblem("Chapter $number is empty in the download.")
        }
        content += ChapterContent(Chapter(key, title), safeXhtml(body))
        preceding = null
    }

    if (content.size != preview.metadata.publishedChapters ||
        content.map { it.chapter.key }.distinct().size != content.size
    ) {
        throw SourceProblem("AO3 returned ${content.size} of ${preview.metadata.publishedChapters} expected chapters. Preview the work again before retrying.")
    }

    val intro = preface.selectFirst("div.meta")?.children()
        ?.filterNot { it.tagName() == "dl" || it.tagName() == "h1" || it.hasClass("byline") || it.hasClass("endnote-link") }
        ?.joinToString("") { it.outerHtml() }.orEmpty()
    val afterword = afterwordSection.selectFirst(".meta")?.html().orEmpty()
    return PublicationContent(content, safeXhtml(intro), safeXhtml(afterword))
}

private fun safeXhtml(markup: String): String {
    val fragment = Jsoup.parseBodyFragment(markup)
    fragment.select("img, svg, audio, video, iframe, object, embed").forEach { media ->
        val label = media.attr("alt").ifBlank { "Embedded media unavailable offline" }
        media.replaceWith(Element("span").text(label))
    }
    val safe = Safelist.relaxed()
        .addTags("abbr", "bdi", "cite", "del", "details", "dfn", "figcaption", "figure", "hr", "ins", "kbd", "mark",
            "q", "rp", "rt", "ruby", "s", "samp", "section", "small", "span", "summary", "time", "u", "var", "wbr")
        .removeTags("img")
        .addAttributes(":all", "title", "id", "lang", "dir")
        .addAttributes("q", "cite")
        .addProtocols("q", "cite", "https", "http")
        .removeProtocols("a", "href", "ftp", "mailto")
        .addProtocols("a", "href", "#")
    val output = Document.OutputSettings().syntax(Document.OutputSettings.Syntax.xml)
        .escapeMode(Entities.EscapeMode.xhtml).prettyPrint(false)
    return Jsoup.clean(fragment.body().html(), "", safe, output)
}
