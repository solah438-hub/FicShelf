package com.eclipsevault.ficshelf.ui.shelf

import android.net.Uri
import com.eclipsevault.ficshelf.FicShelfApplication
import com.eclipsevault.ficshelf.library.EpubPackage
import com.eclipsevault.ficshelf.source.SourceProblem
import com.eclipsevault.ficshelf.source.WorkPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

internal sealed interface DirectEpubState {
    data object Idle : DirectEpubState
    data class Preparing(val bytes: Long = 0, val total: Long = 0) : DirectEpubState
    data class Ready(val title: String) : DirectEpubState
    data object Saving : DirectEpubState
    data class Problem(val message: String) : DirectEpubState
}

internal class DirectEpubExport(
    private val app: FicShelfApplication,
    private val scope: CoroutineScope,
    private val notify: (String) -> Unit,
) {
    private val mutable = MutableStateFlow<DirectEpubState>(DirectEpubState.Idle)
    val state = mutable.asStateFlow()
    private var active: Job? = null
    private var destination: CompletableDeferred<Uri?>? = null

    fun prepare(work: WorkPreview) {
        if (active?.isActive == true || work.assetUrl == null) return
        val selection = CompletableDeferred<Uri?>()
        destination = selection
        mutable.value = DirectEpubState.Preparing()
        active = scope.launch {
            var epub: File? = null
            try {
                val book = withContext(Dispatchers.IO) {
                    val file = File.createTempFile("export-", ".epub", app.cacheDir)
                    epub = file
                    val html = File.createTempFile("story-export-", ".html", app.cacheDir)
                    try {
                        val contents = app.source.download(work, html) { bytes, total ->
                            withContext(Dispatchers.Main.immediate) {
                                if (destination === selection) mutable.value = DirectEpubState.Preparing(bytes, total)
                            }
                        }
                        EpubPackage.write(file, work.reference.url, work.metadata, contents)
                        file
                    } finally {
                        html.delete()
                    }
                }

                mutable.value = DirectEpubState.Ready(work.metadata.title)
                val uri = selection.await()
                if (uri != null) {
                    mutable.value = DirectEpubState.Saving
                    withContext(Dispatchers.IO) {
                        book.inputStream().use { input ->
                            val target = app.contentResolver.openOutputStream(uri, "wt")
                                ?: throw IOException("Android could not open the selected file.")
                            target.use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    output.write(buffer, 0, count)
                                }
                            }
                        }
                    }
                    notify("EPUB saved.")
                }
                mutable.value = DirectEpubState.Idle
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = (error as? SourceProblem)?.message ?: "Could not download or save the EPUB."
                mutable.value = DirectEpubState.Problem(message)
            } finally {
                epub?.delete()
                if (destination === selection) destination = null
            }
        }
    }

    fun choose(uri: Uri?) {
        if (mutable.value is DirectEpubState.Ready) destination?.complete(uri)
    }

    fun cancel() {
        if (mutable.value == DirectEpubState.Saving) return
        active?.cancel()
        destination = null
        mutable.value = DirectEpubState.Idle
    }
}
