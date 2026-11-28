package com.eclipsevault.ficshelf.reader

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.text.HtmlCompat
import com.eclipsevault.ficshelf.library.EpubPackage
import com.eclipsevault.ficshelf.library.StoryRecord
import java.io.File

internal data class PdfOptions(val margins: Int = 48, val includeMetadata: Boolean = false)

internal object PdfExporter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842

    fun write(output: File, story: StoryRecord, epub: File, options: PdfOptions) {
        val metadata = story.details()
        val margin = options.margins.coerceIn(28, 90)
        val bodyWidth = PAGE_WIDTH - margin * 2
        val bodyHeight = PAGE_HEIGHT - margin * 2 - 18
        val document = PdfDocument()
        var pageNumber = 1
        try {
            fun page(draw: (Canvas) -> Unit) {
                val page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                try {
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    draw(canvas)
                    val number = pageNumber.toString()
                    val paint = textPaint(10f)
                    canvas.drawText(number, (PAGE_WIDTH - paint.measureText(number)) / 2, (PAGE_HEIGHT - margin / 2).toFloat(), paint)
                } finally {
                    document.finishPage(page)
                }
                pageNumber++
            }

            fun section(title: String, content: CharSequence) {
                val heading = layout(title, textPaint(22f, true), bodyWidth)
                val headingHeight = minOf(heading.height, bodyHeight / 3)
                val text = layout(content, textPaint(12f), bodyWidth, extraSpacing = 3f)
                var line = 0
                do {
                    val start = line
                    val first = start == 0
                    val y = margin + if (first) headingHeight + 16 else 0
                    val top = text.getLineTop(start)
                    val available = bodyHeight - (y - margin)
                    while (line < text.lineCount && text.getLineBottom(line) - top <= available) line++
                    if (line == start) line++
                    val bottom = text.getLineBottom(line - 1)
                    page { canvas ->
                        if (first) {
                            canvas.save()
                            canvas.clipRect(margin, margin, PAGE_WIDTH - margin, margin + headingHeight)
                            canvas.translate(margin.toFloat(), margin.toFloat())
                            heading.draw(canvas)
                            canvas.restore()
                        }
                        canvas.save()
                        canvas.clipRect(margin, y, PAGE_WIDTH - margin, y + bottom - top)
                        canvas.translate(margin.toFloat(), (y - top).toFloat())
                        text.draw(canvas)
                        canvas.restore()
                    }
                } while (line < text.lineCount)
            }

            val titleText = buildString {
                append(metadata.author)
                if (options.includeMetadata) {
                    if (metadata.fandoms.isNotEmpty()) append("\n\n").append(metadata.fandoms.joinToString(", "))
                    if (metadata.summary.isNotBlank()) append("\n\n").append(metadata.summary)
                    append("\n\n").append(story.sourceUrl)
                }
            }
            section(metadata.title, titleText)
            EpubPackage.contents(epub, story.chapterList()).forEach { (title, html) ->
                val content = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)
                section(title, content)
            }
            output.outputStream().use(document::writeTo)
        } finally {
            document.close()
        }
    }

    private fun textPaint(size: Float, bold: Boolean = false) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = size
        typeface = Typeface.create("serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun layout(text: CharSequence, paint: TextPaint, width: Int, extraSpacing: Float = 0f): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setLineSpacing(extraSpacing, 1f)
            .build()
}
