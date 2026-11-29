package com.vayana.app

import android.content.Context
import android.util.Log
import com.eclipsevault.ficshelf.library.LibraryRepository
import com.eclipsevault.ficshelf.library.ShelfBook
import com.vayana.core.common.Hashing
import com.vayana.core.database.model.BookFormat
import com.vayana.core.database.repository.BookRepository
import com.vayana.core.filesystem.StorageRoots
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map

/** Mirrors committed AO3 EPUBs into the reader's library and keeps the reader's book ID on refresh. */
class Ao3LibraryBridge @Inject constructor(
    @ApplicationContext context: Context,
    private val books: BookRepository,
    private val storage: StorageRoots,
) {
    private val checkpoint = context.getSharedPreferences("ao3-reader-library", Context.MODE_PRIVATE)

    fun readerBookId(storyId: String): Long? = checkpoint.getLong("$storyId.book", -1).takeIf { it > 0 }

    internal suspend fun follow(library: LibraryRepository) {
        library.shelf.map { it.books }.distinctUntilChangedBy { rows ->
            rows.map { it.record.id to it.record.fileName }
        }.collect { rows ->
            for (story in rows) {
                try {
                    sync(story, library.publication(story.record))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w("Ao3LibraryBridge", "Could not sync an AO3 publication", error)
                }
            }
        }
    }

    private suspend fun sync(story: ShelfBook, source: File) {
        val key = story.record.id
        val sourceName = story.record.fileName
        if (checkpoint.getString("$key.file", null) == sourceName || !source.isFile) return

        val oldId = checkpoint.getLong("$key.book", -1)
        val old = if (oldId >= 0) books.getById(oldId) else null
        val hash = source.inputStream().use(Hashing::sha256)
        val duplicate = books.findActiveBySyncIdOrHash("", hash)
        val bookId = if (duplicate != null) {
            duplicate.id
        } else {
            val copy = File.createTempFile("ao3-", ".epub", storage.booksDir)
            var adopted = false
            try {
                source.copyTo(copy, overwrite = true)
                val path = storage.relativize(copy)
                val metadata = story.metadata
                if (old != null) {
                    adopted = books.replaceSource(
                        old.id, old.title, old.author, old.series, old.seriesNumber, old.description,
                        old.coverPath, path, BookFormat.EPUB, hash,
                    )
                    check(adopted)
                    old.id
                } else {
                    val added = books.insertIfNew(
                        title = metadata.title,
                        author = metadata.author,
                        series = metadata.series.firstOrNull(),
                        seriesNumber = null,
                        description = metadata.summary.takeIf(String::isNotBlank),
                        tagsCsv = (metadata.fandoms + metadata.tags).distinct().joinToString(",").ifBlank { null },
                        coverPath = null,
                        filePath = path,
                        format = BookFormat.EPUB,
                        fileHash = hash,
                    )
                    adopted = added != null
                    added?.id ?: checkNotNull(books.findActiveBySyncIdOrHash("", hash)).id
                }
            } finally {
                if (!adopted) copy.delete()
            }
        }
        checkpoint.edit().putString("$key.file", sourceName).putLong("$key.book", bookId).commit()
    }
}
