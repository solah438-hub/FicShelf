package com.eclipsevault.ficshelf.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.eclipsevault.ficshelf.FicShelfApplication
import com.eclipsevault.ficshelf.library.BookmarkRecord
import com.eclipsevault.ficshelf.library.ReaderAlignment
import com.eclipsevault.ficshelf.library.ReaderFont
import com.eclipsevault.ficshelf.library.ReadingTheme
import com.eclipsevault.ficshelf.library.ShelfSettings
import com.eclipsevault.ficshelf.library.StoryRecord
import com.eclipsevault.ficshelf.ui.shelf.ReaderPreferencesPanel
import com.eclipsevault.ficshelf.ui.theme.FicShelfTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.search.search
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.IOException

@OptIn(ExperimentalReadiumApi::class)
class ReaderActivity : FragmentActivity() {
    private val app get() = application as FicShelfApplication
    private val repository get() = app.library
    private val hostId = View.generateViewId()
    private var available by mutableStateOf<OpenedBook?>(null)
    private var problem by mutableStateOf(false)
    private var navigator by mutableStateOf<EpubNavigatorFragment?>(null)
    private var hidden by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Re-create the navigator after the private EPUB and database locator have been opened.
        super.onCreate(null)
        enableEdgeToEdge()
        val storyId = intent.getStringExtra(STORY) ?: run { finish(); return }
        val chapter = intent.getStringExtra(CHAPTER)
        lifecycleScope.launch {
            try {
                val opened = withContext(Dispatchers.IO) { open(storyId, chapter) }
                available = opened
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                problem = true
            }
        }
        setContent {
            val settings by app.preferences.settings.collectAsStateWithLifecycle()
            FicShelfTheme(darkTheme = settings.readingTheme == ReadingTheme.Dark) {
                val loaded = available
                when {
                    problem -> Column(Modifier.fillMaxSize().padding(26.dp), verticalArrangement = Arrangement.Center) {
                        Text("FicShelf could not open this offline story.")
                        TextButton(onClick = ::finish) { Text("Back") }
                    }
                    loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else -> ReadingScreen(loaded, settings)
                }
            }
        }
    }

    private suspend fun open(id: String, requestedChapter: String?): OpenedBook {
        val record = repository.dao.story(id) ?: throw IOException("Story not found")
        val file = repository.publication(record)
        val client = DefaultHttpClient()
        val assets = AssetRetriever(contentResolver, client)
        val parser = DefaultPublicationParser(applicationContext, client, assets, pdfFactory = null)
        val asset = assets.retrieve(file.toUrl(isDirectory = false)).getOrNull()
            ?: throw IOException("The EPUB payload could not be opened")
        val publication = PublicationOpener(parser).open(asset, allowUserInteraction = false).getOrNull()
            ?: throw IOException("Readium could not open the EPUB")
        val previous = repository.dao.position(id)
        val saved = previous?.locator?.let(::decodeLocator)
        val initial = if (requestedChapter != null) {
            publication.readingOrder.find { matchesPath(it, requestedChapter) }?.let(publication::locatorFromLink)
        } else saved?.takeIf { current -> publication.readingOrder.any { it.url() == current.href } }
            ?: publication.readingOrder.find { matchesPath(it, previous?.chapter.orEmpty()) }?.let(publication::locatorFromLink)
        return OpenedBook(record, publication, initial)
    }

    private fun attachNavigator(book: OpenedBook, host: FrameLayout, settings: ShelfSettings) {
        if (navigator != null || supportFragmentManager.isStateSaved) return
        val factory = EpubNavigatorFactory(book.publication).createFragmentFactory(
            initialLocator = book.initial,
            initialPreferences = settings.toReadium(),
            listener = object : EpubNavigatorFragment.Listener {
                override fun onExternalLinkActivated(url: AbsoluteUrl) {
                    val uri = Uri.parse(url.toString())
                    if (uri.scheme in setOf("https", "http")) runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }
                }
            }
        )
        val fragment = factory.instantiate(classLoader, EpubNavigatorFragment::class.java.name) as EpubNavigatorFragment
        supportFragmentManager.commitNow { add(host.id, fragment, "epub") }
        navigator = fragment
        fragment.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                hidden = !hidden
                return true
            }
        })
        lifecycleScope.launch {
            fragment.currentLocator.collect { position -> save(book, position) }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var checkpoint = android.os.SystemClock.elapsedRealtime()
                try {
                    while (true) {
                        delay(10_000)
                        val now = android.os.SystemClock.elapsedRealtime()
                        repository.dao.addReadingTime(book.story.id, (now - checkpoint) / 1_000)
                        checkpoint = now
                    }
                } finally {
                    val seconds = (android.os.SystemClock.elapsedRealtime() - checkpoint) / 1_000
                    if (seconds > 0) withContext(NonCancellable) { repository.dao.addReadingTime(book.story.id, seconds) }
                }
            }
        }
    }

    private suspend fun save(book: OpenedBook, locator: Locator, forceComplete: Boolean = false) {
        val chapters = book.story.chapterList()
        val name = locator.href.toString().substringAfterLast('/').substringBefore('#')
        val chapterIndex = chapters.indexOfFirst { it.href == name }
        val local = locator.locations.progression ?: 0.0
        val afterword = name == "afterword.xhtml"
        if (chapterIndex < 0 && !afterword && name != "intro.xhtml") return
        val progress = when {
            afterword -> 1.0
            chapterIndex < 0 -> 0.0
            else -> (chapterIndex + local) / chapters.size.coerceAtLeast(1)
        }
        val complete = forceComplete || afterword || (chapterIndex >= 0 && chapterIndex == chapters.lastIndex && local >= 0.98)
        repository.savePosition(book.story.id, locator.toJSON().toString(), name, if (forceComplete) 1.0 else progress,
            complete, book.story.fileName)
    }

    private fun configureWindow(fullscreen: Boolean, settings: ShelfSettings) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
        else controller.show(WindowInsetsCompat.Type.systemBars())
        if (settings.keepAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = settings.brightness }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun ReadingScreen(book: OpenedBook, settings: ShelfSettings) {
        val nav = navigator
        val location = nav?.currentLocator?.collectAsStateWithLifecycle()?.value
        val list = book.publication.readingOrder
        val index = list.indexOfFirst { it.url() == location?.href }
        var dialog by rememberSaveable { mutableStateOf<String?>(null) }
        var toolsOpen by rememberSaveable { mutableStateOf(false) }
        val bookmarks by remember(book.story.id) { repository.dao.bookmarks(book.story.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
        val chapter = book.story.chapterList().firstOrNull { it.href == location?.href.toString().substringAfterLast('/') }

        LaunchedEffect(nav, settings) { nav?.submitPreferences(settings.toReadium()) }
        LaunchedEffect(hidden, settings) { configureWindow(hidden, settings) }
        BackHandler(enabled = hidden) { hidden = false }

        Scaffold(topBar = {
            if (!hidden) TopAppBar(
                title = {
                    Column {
                        Text(book.story.details().title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (chapter != null) Text(chapter.title, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::finish) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    TextButton(
                        onClick = { dialog = "settings" },
                        modifier = Modifier.semantics { contentDescription = "Reading appearance" },
                    ) { Text("Aa") }
                    Box {
                        IconButton(onClick = { toolsOpen = true }) { Icon(Icons.Default.MoreVert, "Reader tools") }
                        DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                            DropdownMenuItem(text = { Text("Bookmarks") }, onClick = { toolsOpen = false; dialog = "bookmarks" })
                            DropdownMenuItem(text = { Text("Find in story") }, onClick = { toolsOpen = false; dialog = "search" })
                            DropdownMenuItem(text = { Text("Full screen") }, onClick = { toolsOpen = false; hidden = true })
                        }
                    }
                }
            )
        }, bottomBar = {
            if (!hidden) Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
              Column(Modifier.navigationBarsPadding()) {
                val percent = location?.locations?.totalProgression
                if (percent != null) LinearProgressIndicator(
                    progress = { percent.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { list.getOrNull(index - 1)?.let { nav?.go(it) } }, enabled = index > 0) { Text("Previous") }
                    TextButton(onClick = { dialog = "contents" }) { Text("Contents") }
                    TextButton(onClick = { list.getOrNull(index + 1)?.let { nav?.go(it) } }, enabled = index in 0 until list.lastIndex) { Text("Next") }
                }
              }
            }
        }) { insets ->
            Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
                AndroidView(
                    factory = { context ->
                        FrameLayout(context).apply {
                            id = hostId
                            doOnAttach { attachNavigator(book, this, settings) }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        when (dialog) {
            "settings" -> ModalBottomSheet(onDismissRequest = { dialog = null }) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Reading appearance", style = MaterialTheme.typography.headlineSmall)
                    ReaderPreferencesPanel(settings, app.preferences::change)
                    TextButton(onClick = { dialog = null }) { Text("Done") }
                }
            }
            "contents" -> ReadingDialog("Contents", { dialog = null }) {
                val toc = book.publication.tableOfContents.ifEmpty { list }
                toc.forEach { link ->
                    TextButton(onClick = { nav?.go(link); dialog = null }) {
                        Text(link.title ?: link.href.toString())
                    }
                }
                if (location != null) TextButton(onClick = {
                    lifecycleScope.launch { save(book, location, forceComplete = true) }
                    dialog = null
                }) { Text("Mark as completed") }
            }
            "bookmarks" -> ReadingDialog("Bookmarks", { dialog = null }) {
                TextButton(onClick = {
                    val position = location ?: return@TextButton
                    lifecycleScope.launch {
                        repository.dao.addBookmark(BookmarkRecord(
                            storyId = book.story.id,
                            title = chapter?.title ?: position.title ?: "Reading position",
                            locator = position.toJSON().toString(),
                            createdAt = System.currentTimeMillis()
                        ))
                    }
                }, enabled = location != null) { Text("Bookmark current position") }
                if (bookmarks.isEmpty()) Text("No saved bookmarks.")
                bookmarks.forEach { mark ->
                    val saved = decodeLocator(mark.locator)
                    val readable = saved != null && list.any { it.url() == saved.href }
                    TextButton(onClick = { saved?.let { nav?.go(it) }; dialog = null }, enabled = readable) { Text(mark.title) }
                    if (!readable) Text("This chapter is unavailable in the current version.")
                    TextButton(onClick = { lifecycleScope.launch { repository.dao.removeBookmark(mark.id) } }) { Text("Remove bookmark") }
                }
            }
            "search" -> SearchInBook(book.publication, { dialog = null }) { result -> nav?.go(result); dialog = null }
        }
    }

    override fun onDestroy() {
        val opened = available
        super.onDestroy()
        opened?.publication?.close()
    }

    private data class OpenedBook(val story: StoryRecord, val publication: Publication, val initial: Locator?)

    companion object {
        private const val STORY = "story_id"
        private const val CHAPTER = "chapter"
        fun open(context: Context, story: String, chapter: String? = null): Intent =
            Intent(context, ReaderActivity::class.java).putExtra(STORY, story).putExtra(CHAPTER, chapter)
    }
}

@OptIn(ExperimentalReadiumApi::class)
private fun ShelfSettings.toReadium() = EpubPreferences(
    theme = when (readingTheme) { ReadingTheme.Dark -> Theme.DARK; ReadingTheme.Sepia -> Theme.SEPIA; ReadingTheme.Light -> Theme.LIGHT },
    fontFamily = when (font) { ReaderFont.Serif -> FontFamily.SERIF; ReaderFont.Sans -> FontFamily.SANS_SERIF; ReaderFont.Mono -> FontFamily.MONOSPACE },
    textAlign = when (alignment) { ReaderAlignment.Start -> TextAlign.START; ReaderAlignment.Justify -> TextAlign.JUSTIFY; ReaderAlignment.Center -> TextAlign.CENTER },
    fontSize = size.toDouble(), lineHeight = lineHeight.toDouble(), paragraphSpacing = paragraphSpacing.toDouble(),
    pageMargins = margins.toDouble(), publisherStyles = false, scroll = true,
)

private fun decodeLocator(raw: String): Locator? = runCatching { Locator.fromJSON(JSONObject(raw)) }.getOrNull()

private fun matchesPath(link: Link, path: String): Boolean =
    link.url().toString().substringBefore('#').substringAfterLast('/') == path

@Composable
private fun ReadingDialog(title: String, close: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { content() } },
        confirmButton = { TextButton(onClick = close) { Text("Done") } }
    )
}

@OptIn(ExperimentalReadiumApi::class)
@Composable
private fun SearchInBook(book: Publication, close: () -> Unit, choose: (Locator) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var requested by rememberSaveable { mutableStateOf("") }
    var matches by remember { mutableStateOf<List<Locator>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(requested) {
        if (requested.isBlank()) return@LaunchedEffect
        matches = null
        error = null
        try {
            val results = withContext(Dispatchers.IO) {
                val iterator = book.search(requested) ?: throw IOException("Search is unavailable for this EPUB.")
                try {
                    val found = mutableListOf<Locator>()
                    while (found.size < 80) {
                        val next = iterator.next()
                        if (next is org.readium.r2.shared.util.Try.Failure) throw IOException("Could not search this story.")
                        val page = next.getOrNull()?.locators ?: break
                        found.addAll(page.take(80 - found.size))
                    }
                    found
                } finally {
                    iterator.close()
                }
            }
            matches = results
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "Could not search this story."
        }
    }
    AlertDialog(
        onDismissRequest = close, title = { Text("Find in story") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Search text") })
                when {
                    error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    requested.isBlank() -> Unit
                    matches == null -> CircularProgressIndicator()
                    matches.isNullOrEmpty() -> Text("No matches.")
                    else -> matches.orEmpty().forEach { result ->
                        val text = listOfNotNull(result.text.before, result.text.highlight, result.text.after)
                            .joinToString("").trim().ifBlank { result.title ?: "Matching passage" }
                        TextButton(onClick = { choose(result) }) { Text(text, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { requested = query.trim() }, enabled = query.isNotBlank()) { Text("Search") } },
        dismissButton = { TextButton(onClick = close) { Text("Close") } }
    )
}
