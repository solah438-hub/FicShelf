package com.eclipsevault.ficshelf.source

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

class Ao3AccessTest {
    private val now = Instant.parse("2026-11-28T15:00:00Z").toEpochMilli()
    private val reference = WorkReference("42")

    @Test fun honorsRetryAfterSeconds() {
        assertEquals(now + 90_000, retryDeadline("90", null, now, 0))
        assertEquals(now + 90_000, retryDeadline("90", null, now, 4))
    }

    @Test fun honorsRetryAfterDateRelativeToServerClock() {
        val retry = "Sat, 28 Nov 2026 14:01:30 GMT"
        val serverDate = "Sat, 28 Nov 2026 14:00:00 GMT"
        assertEquals(now + 90_000, retryDeadline(retry, serverDate, now, 0))
    }

    @Test fun fallsBackToIncreasingWaitsWithoutAHint() {
        assertEquals(now + 60_000, retryDeadline(null, null, now, 0))
        assertEquals(now + 240_000, retryDeadline("unknown", null, now, 2))
        assertEquals(now + 960_000, retryDeadline(null, null, now, 9))
        assertEquals(Long.MAX_VALUE, retryDeadline("999999999999999999999", null, now, 0))
    }

    @Test fun acceptsOnlyAnExplicitSameWorkHttpsConsentLink() {
        assertNotNull(AdultPrompt.fromLink(reference, "https://archiveofourown.org/works/42?view_adult=true"))
        assertNull(AdultPrompt.fromLink(reference, "https://archiveofourown.org/works/43?view_adult=true"))
        assertNull(AdultPrompt.fromLink(reference, "https://example.org/works/42?view_adult=true"))
        assertNull(AdultPrompt.fromLink(reference, "http://archiveofourown.org/works/42?view_adult=true"))
        assertNull(AdultPrompt.fromLink(reference, "https://archiveofourown.org/works/42?next=view_adult=true"))
    }

    @Test fun repeatsConsentOnlyForAnUnconfirmedPrompt() {
        val gate = Jsoup.parse("""<a href="/works/42?view_adult=true">Proceed</a>""", reference.url)
        val initial = assertThrows(SourceProblem::class.java) { parsePreview(gate, reference, false) }
        assertEquals(reference, initial.adultPrompt?.reference)
        val after = assertThrows(SourceProblem::class.java) { parsePreview(gate, reference, true) }
        assertNull(after.adultPrompt)
    }

    @Test fun importsCompleteOfficialHtmlAndRejectsTruncatedChapterLists() {
        val archive = """
            <div id="preface">
              <p class="message"><a href="${reference.url}">Original work</a></p>
              <div class="meta"><dl class="tags"><dt>Stats:</dt>
              <dd>Published: 2026-11-28 Words: 1,234 Chapters: 1/?</dd></dl>
              <h1>Title</h1><div class="byline"><a>Author</a></div></div>
            </div>
            <div id="chapters"><div class="userstuff"><p>Chapter</p></div></div>
            <div id="afterword"></div>
        """.trimIndent()
        val imported = parseAo3Html(Jsoup.parse(archive, reference.url))
        assertEquals(reference, imported.reference)
        assertEquals(1_234L, imported.metadata.words)
        assertEquals(1, imported.content.chapters.size)
        assertFalse(imported.metadata.isComplete)
        assertThrows(SourceProblem::class.java) {
            parseAo3Html(Jsoup.parse(archive.replace("Chapters: 1/?", "Chapters: 2/?"), reference.url))
        }
    }
}
