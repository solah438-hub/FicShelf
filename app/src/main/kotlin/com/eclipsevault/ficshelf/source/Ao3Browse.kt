package com.eclipsevault.ficshelf.source

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder

private const val AO3 = "https://archiveofourown.org"

internal data class BrowseRequest(val query: String = "", val completeOnly: Boolean = false, val page: Int = 1) {
    fun url(): URI {
        require(page >= 1)
        val params = mutableListOf<String>()
        val keywords = query.trim()
        val path = if (keywords.isEmpty() && !completeOnly) "/works" else "/works/search"
        if (keywords.isNotEmpty()) {
            params += "work_search%5Bquery%5D=" + URLEncoder.encode(keywords, Charsets.UTF_8.name())
        }
        if (completeOnly) params += "work_search%5Bcomplete%5D=T"
        if (page > 1) params += "page=$page"
        return URI(AO3 + path + if (params.isEmpty()) "" else "?" + params.joinToString("&"))
    }
}

internal data class BrowseWork(
    val reference: WorkReference,
    val title: String,
    val author: String,
    val fandoms: List<String>,
    val summary: String,
    val rating: String,
    val chapters: String,
    val words: String,
)

internal data class BrowseResults(val request: BrowseRequest, val works: List<BrowseWork>, val hasNext: Boolean)

internal fun parseBrowseResults(document: Document, request: BrowseRequest): BrowseResults {
    val main = document.selectFirst("#main") ?: throw invalidListing()
    val listing = main.selectFirst("ol.work.index.group")
    if (listing == null) {
        val searchFinished = main.select("ul.navigation.actions a[href]").any {
            val link = runCatching { URI(it.absUrl("href")) }.getOrNull() ?: return@any false
            link.path == "/works/search" && link.rawQuery.orEmpty().split('&').any { pair ->
                pair == "edit_search=true"
            }
        }
        if (searchFinished && request.url().path == "/works/search") return BrowseResults(request, emptyList(), false)
        throw invalidListing()
    }
    val rows = listing.children().filter {
        it.hasClass("work") && it.hasClass("blurb") && !it.hasClass("mystery") &&
            it.selectFirst("h4.heading img[src$=lockblue.png], h4.heading img[src$=lockred.png]") == null
    }
    val works = rows.mapNotNull(::parseWork).distinctBy { it.reference }
    if (rows.isNotEmpty() && works.isEmpty()) throw invalidListing()
    val hasNext = request.page < Int.MAX_VALUE && main.select(
        ".pagination a[rel=next], .pagination li.next a[href], .pagination a.next[href], nav.pagy a[href]"
    ).any {
        val next = runCatching { URI(it.absUrl("href")) }.getOrNull() ?: return@any false
        next.host in setOf("archiveofourown.org", "www.archiveofourown.org") &&
            next.scheme == "https" && next.path == request.url().path && next.rawQuery.orEmpty()
                .split('&').contains("page=" + (request.page + 1))
    }
    return BrowseResults(request, works, hasNext)
}

private fun parseWork(row: Element): BrowseWork? {
    val heading = row.selectFirst("h4.heading") ?: return null
    val titleLink = heading.select("a[href]").firstNotNullOfOrNull { link ->
        WorkReference.parse(link.absUrl("href"))?.let { it to link.text() }
    } ?: return null
    val (reference, title) = titleLink
    if (title.isBlank() || row.select("h4.heading .restricted, ul.required-tags .restricted").isNotEmpty()) return null
    val author = heading.select("a[rel=author]").joinToString(", ") { it.text() }.ifBlank { "Anonymous" }
    val rating = row.selectFirst("ul.required-tags a > span[class*=rating-]")
    return BrowseWork(
        reference = reference,
        title = title,
        author = author,
        fandoms = row.select("h5.fandoms a.tag").map(Element::text),
        summary = row.selectFirst("blockquote.summary")?.text().orEmpty(),
        rating = rating?.selectFirst(".text")?.text().orEmpty().ifBlank { rating?.attr("title").orEmpty() },
        chapters = row.selectFirst("dl.stats dd.chapters")?.text().orEmpty(),
        words = row.selectFirst("dl.stats dd.words")?.text().orEmpty(),
    )
}

private fun invalidListing() =
    SourceProblem("AO3 did not return a public works listing. You can open this search on AO3.")
