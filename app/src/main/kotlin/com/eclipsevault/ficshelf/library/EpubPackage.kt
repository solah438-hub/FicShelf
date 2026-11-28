package com.eclipsevault.ficshelf.library

import kotlinx.coroutines.ensureActive
import org.jsoup.Jsoup
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

private const val EPUB_MIME = "application/epub+zip"

internal object EpubPackage {
    private data class Section(val key: String, val href: String, val title: String, val content: String)

    suspend fun write(file: File, identifier: String, metadata: WorkMetadata, content: PublicationContent) {
        val sections = buildList {
            if (content.introduction.isNotBlank()) {
                add(Section("intro", "intro.xhtml", "About this work", content.introduction))
            }
            content.chapters.forEach { (chapter, html) ->
                add(Section("c${chapter.key}", chapter.href, chapter.title, html))
            }
            if (content.endNotes.isNotBlank()) {
                add(Section("afterword", "afterword.xhtml", "Afterword", content.endNotes))
            }
        }
        check(content.chapters.size == metadata.publishedChapters && sections.isNotEmpty())
        val title = xml(metadata.title)
        val language = xml(metadata.languageCode)
        val nav = sections.joinToString("") {
            "<li><a href=\"${it.href}\">${xml(it.title)}</a></li>"
        }
        val manifest = sections.joinToString("") {
            "<item id=\"${it.key}\" href=\"${it.href}\" media-type=\"application/xhtml+xml\"/>"
        }
        val spine = sections.joinToString("") { "<itemref idref=\"${it.key}\"/>" }
        val subjects = (metadata.fandoms + metadata.tags).distinct().joinToString("") {
            "<dc:subject>${xml(it)}</dc:subject>"
        }
        val date = runCatching { java.time.LocalDate.parse(metadata.published).toString() }.getOrNull()
            ?.let { "<dc:date>$it</dc:date>" }.orEmpty()
        val description = metadata.summary.takeIf(String::isNotBlank)
            ?.let { "<dc:description>${xml(it)}</dc:description>" }.orEmpty()
        val modified = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        val opf = """<?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="work">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:identifier id="work">${xml(identifier)}</dc:identifier>
                <dc:title>$title</dc:title><dc:creator>${xml(metadata.author)}</dc:creator>
                <dc:language>$language</dc:language>$description
                $date$subjects<meta property="dcterms:modified">$modified</meta>
              </metadata>
              <manifest>
                <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                $manifest
              </manifest>
              <spine>$spine</spine>
            </package>
        """.trimIndent()
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            val mime = EPUB_MIME.toByteArray()
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                compressedSize = size
                crc = CRC32().apply { update(mime) }.value
            })
            zip.write(mime)
            zip.closeEntry()
            zip.add("META-INF/container.xml", """<?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent())
            zip.add("OEBPS/content.opf", opf)
            zip.add("OEBPS/nav.xhtml", page(language, "Contents", """<nav epub:type="toc" id="toc"><h1>Contents</h1><ol>$nav</ol></nav>"""))
            sections.forEach {
                coroutineContext.ensureActive()
                zip.add("OEBPS/${it.href}", page(language, xml(it.title), "<h1>${xml(it.title)}</h1>${it.content}"))
            }
        }
        ZipFile(file).use { book ->
            check(book.getEntry("mimetype")?.method == ZipEntry.STORED)
            check(book.getEntry("OEBPS/content.opf") != null && sections.all { book.getEntry("OEBPS/${it.href}") != null })
        }
    }

    fun contents(file: File, chapters: List<Chapter>): List<Pair<String, String>> = ZipFile(file).use { book ->
        buildList {
            fun addSection(href: String, title: String) {
                val entry = book.getEntry("OEBPS/$href") ?: return
                val document = book.getInputStream(entry).use { Jsoup.parse(it, "UTF-8", "") }
                document.body().selectFirst("h1")?.remove()
                add(title to document.body().html())
            }
            addSection("intro.xhtml", "About this work")
            chapters.forEach { addSection(it.href, it.title) }
            addSection("afterword.xhtml", "Afterword")
        }
    }

    private fun page(language: String, title: String, content: String) =
        """<?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="$language" lang="$language">
              <head><title>$title</title><meta charset="utf-8"/></head><body>$content</body>
            </html>
        """.trimIndent()

    private fun ZipOutputStream.add(name: String, contents: String) {
        putNextEntry(ZipEntry(name))
        write(contents.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun xml(text: String): String = buildString(text.length) {
        text.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (c == '\n' || c == '\r' || c == '\t' || c >= ' ') append(c)
            }
        }
    }
}
