package com.eclipsevault.ficshelf.library

import android.content.Context
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.eclipsevault.ficshelf.source.ImportedWork
import com.eclipsevault.ficshelf.source.WorkPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class ShelfBook(val record: StoryRecord, val metadata: WorkMetadata, val position: ReadingRecord?)
internal data class Bookshelf(
    val books: List<ShelfBook> = emptyList(),
    val downloads: List<DownloadRecord> = emptyList(),
    val collections: List<CollectionRecord> = emptyList(),
    val memberships: List<MembershipRecord> = emptyList(),
)

internal class LibraryRepository(
    private val context: Context,
    private val database: LibraryDatabase,
    private val preferences: ShelfPreferences,
) {
    val dao = database.library()
    private val work = WorkManager.getInstance(context)
    private val queueLock = Mutex()
    private val booksDirectory get() = File(context.filesDir, "publications").apply { mkdirs() }

    val shelf = combine(dao.stories(), dao.reading(), dao.downloads(), dao.collections(), dao.memberships()) {
        stories, positions, downloads, collections, memberships ->
        val byStory = positions.associateBy { it.storyId }
        val books = stories.map { ShelfBook(it, it.details(), byStory[it.id]) }
        Bookshelf(books, downloads, collections, memberships)
    }

    fun publication(story: StoryRecord): File = File(booksDirectory, story.fileName)
    fun newFile(): File = File(booksDirectory, "${UUID.randomUUID()}.epub")

    suspend fun queue(preview: WorkPreview, update: Boolean = false): String = queued {
        val existing = dao.story(preview.reference.id)
        if (!update && existing != null) return@queued "Already in your Library."
        if (update && existing == null) return@queued "This story is no longer in your Library."
        if (dao.activeDownloads().any { it.storyId == preview.reference.id }) {
            return@queued "This story is already queued."
        }
        val asset = preview.assetUrl ?: return@queued "AO3 has no HTML download for this work."
        val request = DownloadRecord(
            id = UUID.randomUUID().toString(),
            storyId = preview.reference.id,
            sourceUrl = preview.reference.url,
            title = preview.metadata.title,
            metadata = preview.metadata.toJson(),
            assetUrl = asset,
            adultConsent = preview.adultConsent,
            update = update,
            queuedAt = System.currentTimeMillis(),
            chapterKeys = JSONArray(preview.chapterKeys).toString()
        )
        dao.addDownload(request)
        schedule(request)
        "Added to Downloads."
    }

    suspend fun importHtml(work: ImportedWork): String = withContext(Dispatchers.IO) {
        val reference = work.reference
        if (dao.story(reference.id) != null) return@withContext "Already in your Library."
        val file = newFile()
        var saved = false
        try {
            EpubPackage.write(file, reference.url, work.metadata, work.content)
            withContext(NonCancellable) {
                saved = queued {
                    database.withTransaction {
                        if (dao.story(reference.id) != null) return@withTransaction false
                        dao.activeDownloads().filter { it.storyId == reference.id }.forEach {
                            dao.advanceDownload(it.id, DownloadStatus.Cancelled)
                        }
                        val date = System.currentTimeMillis()
                        val details = work.metadata.toJson()
                        dao.saveStory(StoryRecord(
                            id = reference.id, sourceUrl = reference.url, metadata = details,
                            chapters = encodeChapters(work.content.chapters.map { it.chapter }),
                            fileName = file.name, fileBytes = file.length(), addedAt = date, downloadedAt = date,
                        ))
                        dao.addDownload(DownloadRecord(
                            id = UUID.randomUUID().toString(), storyId = reference.id, sourceUrl = reference.url,
                            title = work.metadata.title, metadata = details, assetUrl = "", adultConsent = false,
                            update = false, queuedAt = date, status = DownloadStatus.Complete,
                        ))
                        true
                    }
                }
            }
            if (saved) "Added to your Library." else "Already in your Library."
        } finally {
            if (!saved) file.delete()
        }
    }

    suspend fun retry(previous: DownloadRecord): String = queued {
        if (dao.activeDownloads().any { it.storyId == previous.storyId }) return@queued "This story is already queued."
        val exists = dao.story(previous.storyId) != null
        if (previous.update != exists) {
            return@queued if (exists) "This story is already in your Library." else "This story is no longer in your Library."
        }
        val next = previous.copy(
            id = UUID.randomUUID().toString(), queuedAt = System.currentTimeMillis(),
            status = DownloadStatus.Queued, bytes = 0, total = 0, error = null,
        )
        dao.addDownload(next)
        schedule(next)
        "Download queued."
    }

    suspend fun recoverDownloads() = queued {
        dao.activeDownloads().forEach { request ->
            val scheduled = work.getWorkInfosByTag(tag(request.id)).get().any { !it.state.isFinished }
            if (!scheduled) schedule(request)
        }
    }

    suspend fun cancel(id: String) = queued {
        dao.advanceDownload(id, DownloadStatus.Cancelled)
    }

    suspend fun removeStory(id: String) = queued {
        val file = database.withTransaction {
            val story = dao.story(id) ?: return@withTransaction null
            dao.activeDownloads().filter { it.storyId == id }.forEach {
                dao.advanceDownload(it.id, DownloadStatus.Cancelled)

            }
            dao.deleteStory(id)
            publication(story)
        }
        file?.delete()
        Unit
    }

    suspend fun finishDownload(
        download: DownloadRecord, file: File, metadata: WorkMetadata, chapters: List<Chapter>,
    ): Boolean {
        // An open reader or export can still be using the previous file. Startup clears retired copies.
        return database.withTransaction {
            val current = dao.download(download.id) ?: return@withTransaction false
            if (current.status !in DownloadStatus.active) return@withTransaction false
            val previous = dao.story(download.storyId)
            if (download.update != (previous != null)) {
                dao.advanceDownload(download.id, DownloadStatus.Failed, error = "The Library changed while this download was running.")
                return@withTransaction false
            }
            val time = System.currentTimeMillis()
            val story = StoryRecord(
                download.storyId, download.sourceUrl, metadata.toJson(), encodeChapters(chapters),
                file.name, file.length(), previous?.addedAt ?: time, time,
                previous?.favorite ?: false, download.adultConsent,
            )
            dao.saveStory(story)
            val position = dao.position(story.id)
            if (position != null && previous != null) {
                val before = previous.chapterList()
                if (before.map { it.href } != chapters.map { it.href }) {
                    val currentHref = position.chapter.substringAfterLast('/')
                    val beforeAt = before.indexOfFirst { it.href == currentHref }
                    val newAt = chapters.indexOfFirst { it.href == currentHref }
                    val hasNewChapters = chapters.any { chapter -> before.none { it.href == chapter.href } }
                    val newFromAfterword = currentHref == "afterword.xhtml" && hasNewChapters
                    val shouldMove = newAt < 0 && (beforeAt >= 0 || newFromAfterword)
                    val target = when {
                        newFromAfterword -> chapters.indexOfFirst { chapter -> before.none { it.href == chapter.href } }
                        beforeAt >= 0 && newAt < 0 -> beforeAt.coerceAtMost(chapters.lastIndex)
                        else -> newAt
                    }
                    val progress = if (target < 0) 0.0 else target.toDouble() / chapters.size
                    val complete = position.completed && !hasNewChapters
                    dao.savePosition(position.copy(
                        locator = if (shouldMove) "" else position.locator,
                        chapter = if (shouldMove) chapters[target].href else position.chapter,
                        progress = if (complete) 1.0 else progress,
                        completed = complete,
                    ))
                }
            }
            dao.advanceDownload(download.id, DownloadStatus.Complete, current.bytes, current.total)
            true
        }
    }

    suspend fun savePosition(
        id: String, locator: String, chapter: String, progress: Double, completed: Boolean, fileName: String,
    ) = database.withTransaction {
        if (dao.story(id)?.fileName == fileName) {
            val previous = dao.position(id)
            val finished = completed || previous?.completed == true
            dao.savePosition(ReadingRecord(
                id, locator, chapter, (if (finished) 1.0 else progress.coerceIn(0.0, 1.0)), System.currentTimeMillis(),
                previous?.seconds ?: 0, finished,
            ))
        }
    }

    suspend fun cleanRetiredFiles() = withContext(Dispatchers.IO) {
        val retained = dao.publicationNames().toSet()
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)
        booksDirectory.listFiles().orEmpty().filter {
            it.extension == "epub" && it.name !in retained && it.lastModified() < cutoff
        }.forEach { it.delete() }
        context.cacheDir.listFiles().orEmpty().filter {
            it.lastModified() < cutoff && ((it.name.startsWith("story-") && it.extension == "html") ||
                (it.name.startsWith("export-") && it.extension == "epub"))
        }.forEach { it.delete() }
    }

    private suspend fun schedule(request: DownloadRecord) {
        val network = if (preferences.settings.value.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val job = OneTimeWorkRequestBuilder<StoryDownloadWorker>()
            .setInputData(workDataOf(StoryDownloadWorker.ID to request.id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .addTag(tag(request.id))
            .build()
        work.enqueueUniqueWork("ficshelf-story-downloads", ExistingWorkPolicy.APPEND_OR_REPLACE, job).result.get()
    }

    private fun tag(id: String) = "story-download-$id"

    private suspend fun <T> queued(block: suspend () -> T): T =
        withContext(Dispatchers.IO) { queueLock.withLock { block() } }
}
