package com.eclipsevault.ficshelf.library

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.eclipsevault.ficshelf.FicShelfApplication
import com.eclipsevault.ficshelf.source.SourceProblem
import com.eclipsevault.ficshelf.source.WorkPreview
import com.eclipsevault.ficshelf.source.WorkReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlin.coroutines.coroutineContext

internal class StoryDownloadWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    private val app = context.applicationContext as FicShelfApplication

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(ID) ?: return@withContext Result.success()
        val repository = app.library
        val dao = repository.dao
        val request = dao.download(id) ?: return@withContext Result.success()
        if (request.status !in DownloadStatus.active) return@withContext Result.success()

        var html: File? = null
        var epub: File? = null
        var committed = false
        try {
            val reference = WorkReference.parse(request.sourceUrl) ?: throw SourceProblem("Invalid AO3 work URL.")
            val keys = JSONArray(request.chapterKeys).run { List(length()) { getString(it) } }
            val metadata = WorkMetadata.fromJson(request.metadata)
            val preview = WorkPreview(reference, metadata, request.assetUrl, keys, request.adultConsent)
            html = File.createTempFile("story-", ".html", applicationContext.cacheDir)
            val content = app.source.download(preview, html) { bytes, total ->
                if (dao.advanceDownload(id, DownloadStatus.Downloading, bytes, total) == 0) {
                    throw DownloadStopped()
                }
            }
            coroutineContext.ensureActive()
            val htmlSize = html.length()
            if (dao.advanceDownload(id, DownloadStatus.Preparing, htmlSize, htmlSize) == 0) {
                return@withContext Result.success()
            }
            val prepared = repository.newFile()
            epub = prepared
            EpubPackage.write(prepared, reference.url, metadata, content)
            coroutineContext.ensureActive()
            withContext(NonCancellable) {
                committed = repository.finishDownload(request, prepared, metadata, content.chapters.map { it.chapter })
            }
            Result.success()
        } catch (_: DownloadStopped) {
            Result.success()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { dao.advanceDownload(id, DownloadStatus.Queued) }
            throw cancelled
        } catch (error: Exception) {
            if (error is SourceProblem && error.retryAt != null) {
                val queued = dao.advanceDownload(id, DownloadStatus.Queued, error = error.message) != 0
                return@withContext if (queued) Result.retry() else Result.success()
            }
            val temporary = (error is SourceProblem && error.temporary) ||
                error is SocketTimeoutException || error is ConnectException
            if (temporary && runAttemptCount < 2) {
                dao.advanceDownload(id, DownloadStatus.Queued)
                Result.retry()
            } else {
                val detail = (error as? SourceProblem)?.message ?: "Could not download and save this work."
                dao.advanceDownload(id, DownloadStatus.Failed, error = detail)
                Result.success()
            }
        } finally {
            html?.delete()
            if (!committed) epub?.delete()
        }
    }

    companion object { const val ID = "download_id" }
}

private class DownloadStopped : java.io.IOException()
