package com.eclipsevault.ficshelf.source

import com.eclipsevault.ficshelf.library.EpubPackage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

class EpubThematicBreakTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun preservesThematicBreakBetweenParagraphsInEpub() = runBlocking {
        val source = files.newFile("work.html")
        source.writeText(
            """
            <!doctype html><html><body>
            <div id="preface">
              <p class="message"><a href="https://archiveofourown.org/works/42">Original work</a></p>
              <div class="meta"><h1>Title</h1><dl class="tags"><dt>Stats:</dt><dd>Chapters: 1/1</dd></dl></div>
            </div>
            <div id="chapters"><div class="userstuff"><p>First scene</p><hr><p>Second scene</p></div></div>
            <div id="afterword"></div>
            </body></html>
            """.trimIndent()
        )
        val work = readAo3Html(source)
        val epub = files.newFile("work.epub")
        EpubPackage.write(epub, work.reference.url, work.metadata, work.content)
        ZipFile(epub).use { zip ->
            val chapter = work.content.chapters.single().chapter
            val entry = zip.getEntry("OEBPS/" + chapter.href)
            val document = zip.getInputStream(entry).use { stream ->
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stream)
            }
            val body = document.getElementsByTagName("body").item(0).childNodes
            val tags = (0 until body.length).map { body.item(it).nodeName }.filterNot { it == "#text" }
            assertEquals(listOf("h1", "p", "hr", "p"), tags)
        }
    }
}
