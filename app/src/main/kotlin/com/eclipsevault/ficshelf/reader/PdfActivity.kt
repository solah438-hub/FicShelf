package com.eclipsevault.ficshelf.reader

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.eclipsevault.ficshelf.ui.theme.FicShelfTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

class PdfActivity : ComponentActivity() {
    private var book by mutableStateOf<PdfBook?>(null)
    private var openError by mutableStateOf<String?>(null)
    private val positions by lazy { getSharedPreferences("pdf_positions", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val uri = intent.data
        if (uri == null) { finish(); return }
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val file = contentResolver.openFileDescriptor(uri, "r")
                        ?: error("Could not open PDF")
                    val renderer = try { PdfRenderer(file) } catch (error: Exception) { file.close(); throw error }
                    withContext(NonCancellable + Dispatchers.Main) {
                        if (isDestroyed) renderer.close() else book = PdfBook(renderer)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                openError = "This PDF could not be opened."
            }
        }
        setContent {
            FicShelfTheme {
                val pdf = book
                when {
                    openError != null -> Scaffold { padding ->
                        Column(Modifier.padding(padding).padding(20.dp)) {
                            Text(openError.orEmpty())
                            TextButton(onClick = ::finish) { Text("Back") }
                        }
                    }
                    pdf == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    else -> PdfScreen(
                        pdf, positions.getInt(uri.toString(), 0), ::finish,
                        reposition = { positions.edit().putInt(uri.toString(), it).apply() },
                        fullscreen = { setFullscreen(it) }
                    )
                }
            }
        }
    }

    private fun setFullscreen(fullscreen: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
    }

    override fun onDestroy() {
        val opened = book
        if (opened != null) lifecycleScope.launch(NonCancellable + Dispatchers.IO) { opened.close() }
        super.onDestroy()
    }

    companion object {
        fun open(context: Context, uri: Uri) =
            Intent(context, PdfActivity::class.java).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

private class PdfBook(private val renderer: PdfRenderer) {
    private val lock = Mutex()
    val count = renderer.pageCount

    suspend fun render(index: Int): Bitmap = withContext(Dispatchers.IO) {
        lock.withLock {
            renderer.openPage(index).use { page ->
                val scale = 1750f / maxOf(page.width, page.height).coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(
                    (page.width * scale).toInt().coerceAtLeast(1),
                    (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888,
                )
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    @RequiresApi(35)
    suspend fun search(query: String): List<Int> = withContext(Dispatchers.IO) {
        val found = mutableListOf<Int>()
        for (index in 0 until count) {
            coroutineContext.ensureActive()
            val matched = lock.withLock { renderer.openPage(index).use { it.searchText(query).isNotEmpty() } }
            if (matched) found += index
        }
        found
    }

    suspend fun close() = lock.withLock { renderer.close() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdfScreen(
    book: PdfBook, initial: Int, back: () -> Unit, reposition: (Int) -> Unit, fullscreen: (Boolean) -> Unit,
) {
    if (book.count <= 0) {
        Column(Modifier.padding(24.dp)) { Text("This PDF has no pages."); TextButton(onClick = back) { Text("Back") } }
        return
    }
    var page by rememberSaveable { mutableStateOf(initial.coerceIn(0, book.count - 1)) }
    var fitWidth by rememberSaveable { mutableStateOf(false) }
    var full by rememberSaveable { mutableStateOf(false) }
    var jump by rememberSaveable { mutableStateOf(false) }
    var find by rememberSaveable { mutableStateOf(false) }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    var pageText by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var matches by remember { mutableStateOf<List<Int>?>(null) }
    var searchError by remember { mutableStateOf(false) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderError by remember { mutableStateOf(false) }
    var scale by remember(page, fitWidth) { mutableStateOf(1f) }
    var offset by remember(page, fitWidth) { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale > 1f || fitWidth) offset + pan else Offset.Zero
    }
    LaunchedEffect(page, book) {
        bitmap = null
        renderError = false
        reposition(page)
        try { bitmap = book.render(page) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { renderError = true }
    }
    LaunchedEffect(submitted) {
        if (submitted.isBlank() || Build.VERSION.SDK_INT < 35) return@LaunchedEffect
        matches = null
        searchError = false
        try { matches = book.search(submitted) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { searchError = true }
    }
    BackHandler(enabled = full) { full = false }
    SideEffect { fullscreen(full) }

    Scaffold(topBar = {
        if (!full) TopAppBar(
            title = { Text("PDF reader") },
            navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                Box {
                    IconButton(onClick = { toolsOpen = true }) { Icon(Icons.Default.MoreVert, "PDF tools") }
                    DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                        DropdownMenuItem(text = { Text(if (fitWidth) "Fit page" else "Fit width") }, onClick = {
                            toolsOpen = false; fitWidth = !fitWidth
                        })
                        if (Build.VERSION.SDK_INT >= 35) DropdownMenuItem(text = { Text("Find in PDF") }, onClick = {
                            toolsOpen = false; find = true
                        })
                        DropdownMenuItem(text = { Text("Full screen") }, onClick = { toolsOpen = false; full = true })
                    }
                }
            },
        )
    }, bottomBar = {
        if (!full) Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = { page-- }, enabled = page > 0) { Text("Previous") }
                TextButton(onClick = { pageText = (page + 1).toString(); jump = true }) { Text("${page + 1} / ${book.count}") }
                TextButton(onClick = { page++ }, enabled = page < book.count - 1) { Text("Next") }
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.Center) {
                val frame = bitmap
                when {
                    renderError -> Text("This page could not be displayed.", color = MaterialTheme.colorScheme.error)
                    frame == null -> CircularProgressIndicator()
                    else -> Image(
                        bitmap = frame.asImageBitmap(),
                        contentDescription = "Page ${page + 1}",
                        contentScale = if (fitWidth) ContentScale.FillWidth else ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().transformable(transform).graphicsLayer {
                            scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                        },
                    )
                }
                if (full) TextButton(onClick = { full = false }, modifier = Modifier.align(Alignment.TopEnd)) { Text("Show controls") }
            }
        }
    }
    if (jump) AlertDialog(
        onDismissRequest = { jump = false }, title = { Text("Go to page") },
        text = { OutlinedTextField(pageText, { pageText = it }, label = { Text("Page number") }, singleLine = true) },
        confirmButton = {
            val target = pageText.toIntOrNull()
            TextButton(onClick = { target?.let { page = it - 1 }; jump = false },
                enabled = target != null && target in 1..book.count) { Text("Go") }
        },
        dismissButton = { TextButton(onClick = { jump = false }) { Text("Cancel") } }
    )
    if (find) AlertDialog(
        onDismissRequest = { find = false }, title = { Text("Find in PDF") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(query, { query = it }, label = { Text("Search text") }, singleLine = true)
                when {
                    searchError -> Text("This PDF could not be searched.")
                    submitted.isBlank() -> Unit
                    matches == null -> CircularProgressIndicator()
                    matches.isNullOrEmpty() -> Text("No matching pages.")
                    else -> matches.orEmpty().forEach { match ->
                        TextButton(onClick = { page = match; find = false }) { Text("Page ${match + 1}") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submitted = query.trim() }, enabled = query.isNotBlank()) { Text("Search") }
        },
        dismissButton = { TextButton(onClick = { find = false }) { Text("Close") } }
    )
}
