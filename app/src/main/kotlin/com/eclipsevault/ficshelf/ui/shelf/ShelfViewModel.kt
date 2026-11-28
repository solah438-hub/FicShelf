package com.eclipsevault.ficshelf.ui.shelf

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eclipsevault.ficshelf.FicShelfApplication
import com.eclipsevault.ficshelf.library.Bookshelf
import com.eclipsevault.ficshelf.library.CollectionRecord
import com.eclipsevault.ficshelf.library.DownloadRecord
import com.eclipsevault.ficshelf.library.MembershipRecord
import com.eclipsevault.ficshelf.library.ShelfBook
import com.eclipsevault.ficshelf.library.ShelfSettings
import com.eclipsevault.ficshelf.reader.PdfExporter
import com.eclipsevault.ficshelf.reader.PdfOptions
import com.eclipsevault.ficshelf.source.AdultPrompt
import com.eclipsevault.ficshelf.source.DOWNLOAD_LIMIT
import com.eclipsevault.ficshelf.source.SourceProblem
import com.eclipsevault.ficshelf.source.readAo3Html
import com.eclipsevault.ficshelf.source.WorkPreview
import com.eclipsevault.ficshelf.source.WorkReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

internal sealed interface PreviewState {
    data object Idle : PreviewState
    data object Loading : PreviewState
    data class Problem(val message: String, val reference: WorkReference? = null) : PreviewState
    data class NeedsConsent(val prompt: AdultPrompt) : PreviewState
    data class Saved(val message: String) : PreviewState
    data class Found(val work: WorkPreview) : PreviewState
}

internal sealed interface StoryUpdate {
    data object Checking : StoryUpdate
    data class Current(val work: WorkPreview) : StoryUpdate
    data class Problem(val message: String) : StoryUpdate
    data class NeedsConsent(val prompt: AdultPrompt) : StoryUpdate
    data class Found(val work: WorkPreview) : StoryUpdate
}

internal class ShelfViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FicShelfApplication
    private val library = app.library
    val settings = app.preferences.settings

    val data = library.shelf.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Bookshelf())
    private val messages = Channel<String>(Channel.BUFFERED)
    val notices = messages.receiveAsFlow()
    val directEpub = DirectEpubExport(app, viewModelScope, ::notify)
    private val mutablePreview = MutableStateFlow<PreviewState>(PreviewState.Idle)
    val preview = mutablePreview.asStateFlow()
    private val mutableUpdates = MutableStateFlow<Map<String, StoryUpdate>>(emptyMap())
    val updates = mutableUpdates.asStateFlow()
    private var previewJob: Job? = null

    fun changeSettings(change: (ShelfSettings) -> ShelfSettings) = app.preferences.change(change)

    fun clearPreview() {
        directEpub.cancel()
        previewJob?.cancel()
        mutablePreview.value = PreviewState.Idle
    }

    fun findWork(input: String) {
        directEpub.cancel()
        previewJob?.cancel()
        val reference = WorkReference.parse(input)
        if (reference == null) {
            mutablePreview.value = PreviewState.Problem("Enter a valid AO3 work URL.")
            return
        }
        loadPreview(reference)
    }

    fun confirmPreview(prompt: AdultPrompt) {
        if ((preview.value as? PreviewState.NeedsConsent)?.prompt == prompt) {
            loadPreview(prompt.reference, prompt)
        }
    }

    private fun loadPreview(reference: WorkReference, approved: AdultPrompt? = null) {
        previewJob?.cancel()
        mutablePreview.value = PreviewState.Loading
        previewJob = viewModelScope.launch {
            mutablePreview.value = try {
                PreviewState.Found(app.source.preview(reference, approved))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                (error as? SourceProblem)?.adultPrompt?.let { PreviewState.NeedsConsent(it) }
                    ?: PreviewState.Problem(sourceMessage(error), reference)
            }
        }
    }

    fun importHtml(uri: Uri) {
        directEpub.cancel()
        previewJob?.cancel()
        mutablePreview.value = PreviewState.Loading
        previewJob = viewModelScope.launch {
            mutablePreview.value = try {
                val message = withContext(Dispatchers.IO) {
                    val file = File.createTempFile("story-file-", ".html", app.cacheDir)
                    try {
                        val input = app.contentResolver.openInputStream(uri)
                            ?: throw IOException("Android could not open the selected HTML file.")
                        input.use { source ->
                            file.outputStream().buffered().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val size = source.read(buffer)
                                    if (size == -1) break
                                    total += size
                                    if (total > DOWNLOAD_LIMIT) throw SourceProblem("This file exceeds FicShelf’s 64 MB limit.")
                                    output.write(buffer, 0, size)
                                }
                            }
                        }
                        library.importHtml(readAo3Html(file))
                    } finally {
                        file.delete()
                    }
                }
                PreviewState.Saved(message)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                PreviewState.Problem((error as? IOException)?.message ?: "Could not read the selected AO3 HTML file.")
            }
        }
    }

    fun queue(preview: WorkPreview, update: Boolean = false) = runAction {
        messages.send(library.queue(preview, update))
        if (update) mutableUpdates.value = mutableUpdates.value - preview.reference.id
    }

    fun checkForStoryUpdate(book: ShelfBook, approved: AdultPrompt? = null) {
        val id = book.record.id
        val current = mutableUpdates.value[id]
        if (current == StoryUpdate.Checking) return
        if (approved != null && (current as? StoryUpdate.NeedsConsent)?.prompt != approved) return
        val reference = WorkReference.parse(book.record.sourceUrl) ?: return
        mutableUpdates.value = mutableUpdates.value + (id to StoryUpdate.Checking)
        viewModelScope.launch {
            val result = try {
                val fresh = app.source.preview(reference, approved)
                val before = book.metadata
                val after = fresh.metadata
                if (before != after) StoryUpdate.Found(fresh) else StoryUpdate.Current(fresh)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                (error as? SourceProblem)?.adultPrompt?.let { StoryUpdate.NeedsConsent(it) }
                    ?: StoryUpdate.Problem(sourceMessage(error))
            }
            mutableUpdates.value = mutableUpdates.value + (id to result)
        }
    }

    fun dismissUpdateConsent(id: String) {
        if (mutableUpdates.value[id] is StoryUpdate.NeedsConsent) mutableUpdates.value = mutableUpdates.value - id
    }

    fun notify(message: String) {
        messages.trySend(message)
    }

    fun cancel(id: String) = runAction { library.cancel(id) }
    fun retry(record: DownloadRecord) = runAction { messages.send(library.retry(record)) }
    fun favorite(id: String) = runAction { library.dao.toggleFavorite(id) }
    fun remove(id: String) = runAction { library.removeStory(id) }

    fun saveCollection(name: String, id: Long? = null) = runAction {
        val title = name.trim()
        if (title.isBlank()) return@runAction
        if (data.value.collections.any { it.id != id && it.name.equals(title, ignoreCase = true) }) {
            messages.send("A collection with that name already exists.")
        } else if (id == null) {
            library.dao.addCollection(CollectionRecord(name = title))
        } else {
            library.dao.renameCollection(id, title)
        }
    }

    fun removeCollection(id: Long) = runAction { library.dao.removeCollection(id) }

    fun setMembership(story: String, collection: Long, member: Boolean) = runAction {
        if (member) library.dao.addMembership(MembershipRecord(story, collection))
        else library.dao.removeMembership(story, collection)
    }

    fun export(book: ShelfBook, uri: Uri, pdf: PdfOptions? = null) = runAction {
        withContext(Dispatchers.IO) {
            val current = library.dao.story(book.record.id) ?: throw IOException("This story is no longer available.")
            val ebook = library.publication(current)
            val generated = pdf?.let { File.createTempFile("export-", ".pdf", app.cacheDir) }
            try {
                val file = generated?.also { PdfExporter.write(it, current, ebook, pdf) } ?: ebook
                file.inputStream().use { input ->
                    app.contentResolver.openOutputStream(uri, "wt")?.use(input::copyTo)
                        ?: throw IOException("Android could not open the selected file.")
                }
            } finally {
                generated?.delete()
            }
        }
        messages.send(if (pdf == null) "EPUB exported." else "PDF exported.")
    }

    private fun runAction(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            messages.send(if (error is IOException) error.message ?: "Could not complete the action." else "Could not complete the action.")
        }
    }

    private fun sourceMessage(error: Exception) = (error as? SourceProblem)?.message
        ?: "Could not connect to AO3. Check your network and try again."
}
