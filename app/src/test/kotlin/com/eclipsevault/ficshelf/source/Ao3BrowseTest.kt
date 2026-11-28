package com.eclipsevault.ficshelf.source

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Ao3BrowseTest {
    @Test fun buildsSeparatePublicBrowseAndSearchRequests() {
        assertEquals("https://archiveofourown.org/works?page=2", BrowseRequest(page = 2).url().toString())
        assertEquals(
            "https://archiveofourown.org/works/search?work_search%5Bquery%5D=A+%26+B%2F%E7%8C%AB&work_search%5Bcomplete%5D=T&page=3",
            BrowseRequest(" A & B/猫 ", completeOnly = true, page = 3).url().toString()
        )
    }

    @Test fun parsesPublicWorksAndSupportedNextPage() {
        val listing = Jsoup.parse("""
            <main id="main">
              <ol class="work index group"><li class="work blurb group">
                <h4 class="heading"><a href="/works/42">Title</a> by <a rel="author" href="/users/name">Author</a></h4>
                <h5 class="fandoms"><a class="tag" href="/tags/A">Fandom</a></h5>
                <ul class="required-tags"><li><a><span class="rating-general-audience"><span class="text">General Audiences</span></span></a></li></ul>
                <blockquote class="userstuff summary"><p>Summary</p></blockquote>
                <dl class="stats"><dd class="words">1,234</dd><dd class="chapters">2/?</dd></dl>
              </li></ol>
              <nav class="pagination"><a rel="next" href="/works?page=2">Next</a></nav>
            </main>
        """.trimIndent(), "https://archiveofourown.org/works")
        val page = parseBrowseResults(listing, BrowseRequest())
        assertEquals(WorkReference("42"), page.works.single().reference)
        assertEquals("Author", page.works.single().author)
        assertEquals("Fandom", page.works.single().fandoms.single())
        assertEquals("2/?", page.works.single().chapters)
        assertEquals("General Audiences", page.works.single().rating)
        assertTrue(page.hasNext)
        listing.selectFirst("nav")?.attr("class", "pagy nav")
        listing.selectFirst("nav a")?.removeAttr("rel")
        assertTrue(parseBrowseResults(listing, BrowseRequest()).hasNext)
        listing.selectFirst("nav a")?.attr("href", "https://example.org/works?page=2")
        assertFalse(parseBrowseResults(listing, BrowseRequest()).hasNext)
    }

    @Test fun distinguishesEmptySearchFromAnUnexpectedPage() {
        val request = BrowseRequest("keywords")
        val empty = Jsoup.parse("""
            <main id="main"><ul class="navigation actions"><li>
            <a href="/works/search?edit_search=true">Edit Your Search</a></li></ul></main>
        """.trimIndent(), request.url().toString())
        assertTrue(parseBrowseResults(empty, request).works.isEmpty())
        assertThrows(SourceProblem::class.java) {
            parseBrowseResults(Jsoup.parse("<h1>Challenge</h1>", request.url().toString()), request)
        }
    }

    @Test fun normalizesBrowserSharesAndDropsConsentParameters() {
        val shared = "Story title\nhttps://archiveofourown.org/works/42/chapters/15?view_adult=true"
        assertEquals("https://archiveofourown.org/works/42", workFromSharedText(shared)?.url)
        assertEquals(WorkReference("42"), workFromSharedText("See (https://archiveofourown.org/works/42)."))
        assertNull(workFromSharedText("https://example.org/works/42"))
        assertNull(workFromSharedText("https://archiveofourown.org/tags/42"))
    }
}
