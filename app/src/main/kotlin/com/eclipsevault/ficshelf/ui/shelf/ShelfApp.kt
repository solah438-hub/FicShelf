package com.eclipsevault.ficshelf.ui.shelf

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eclipsevault.ficshelf.SharedAo3Link
import com.eclipsevault.ficshelf.FicShelfApplication
import com.eclipsevault.ficshelf.library.AppTheme
import com.eclipsevault.ficshelf.library.ShelfBook
import com.eclipsevault.ficshelf.reader.PdfActivity
import com.eclipsevault.ficshelf.reader.ReaderActivity
import com.eclipsevault.ficshelf.source.WorkReference
import com.eclipsevault.ficshelf.ui.settings.AboutFicShelf
import com.eclipsevault.ficshelf.ui.settings.AppUpdatesPanel
import com.eclipsevault.ficshelf.ui.settings.SettingsCategory
import com.eclipsevault.ficshelf.ui.settings.SettingsCategoryPage
import com.eclipsevault.ficshelf.ui.settings.SettingsDirectory
import com.eclipsevault.ficshelf.ui.theme.FicShelfTheme

private enum class ShelfTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Default.Home), Browse("Browse", Icons.Default.Search), Library("Library", Icons.AutoMirrored.Filled.List),
    Downloads("Downloads", Icons.Default.KeyboardArrowDown), Settings("Settings", Icons.Default.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShelfApp(
    shared: SharedAo3Link? = null,
    shareHandled: (SharedAo3Link) -> Unit = {},
    ao3ToolsOnly: Boolean = false,
    model: ShelfViewModel = viewModel(),
) {
    val shelf by model.data.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable {
        mutableStateOf(when {
            !ao3ToolsOnly -> ShelfTab.Home.name
            shared != null -> ShelfTab.Library.name
            else -> ShelfTab.Browse.name
        })
    }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var storyId by rememberSaveable { mutableStateOf<String?>(null) }
    var previousPage by rememberSaveable { mutableStateOf<String?>(null) }
    var importUrl by rememberSaveable { mutableStateOf("") }
    var importSession by rememberSaveable { mutableStateOf(0) }
    var importReturnPage by rememberSaveable { mutableStateOf<String?>(null) }
    var utilityReturnPage by rememberSaveable { mutableStateOf<String?>(null) }
    val tabState = rememberSaveableStateHolder()
    val currentTab = ShelfTab.valueOf(tab)
    val category = SettingsCategory.entries.firstOrNull { page == "settings/" + it.name }

    fun showStory(book: ShelfBook) {
        previousPage = page
        storyId = book.record.id
        page = "story"
    }
    fun closePage() {
        when (page) {
            "import" -> {
                model.clearPreview()
                page = importReturnPage
                importReturnPage = null
            }
            "story" -> {
                page = previousPage
                previousPage = null
            }
            "collections", "statistics", "storage" -> {
                page = utilityReturnPage
                utilityReturnPage = null
            }
            else -> page = null
        }
    }

    fun openUtility(target: String) {
        utilityReturnPage = page
        page = target
    }

    fun openImport(reference: WorkReference? = null) {
        model.clearPreview()
        if (page != "import") importReturnPage = page
        page = "import"
        importUrl = reference?.url.orEmpty()
        importSession++
        if (reference != null) model.findWork(reference.url)
    }

    fun read(book: ShelfBook, chapter: String? = null) {
        if (ao3ToolsOnly && chapter == null &&
            (context.applicationContext as? FicShelfApplication)
                ?.openInMainReader(context, book.record.id) == true
        ) return
        context.startActivity(ReaderActivity.open(context, book.record.id, chapter))
    }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let { uri ->
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            context.startActivity(PdfActivity.open(context, uri))
        }
    }

    LaunchedEffect(model) { model.notices.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(shared) {
        if (shared != null) {
            val reference = shared.reference
            if (reference == null) model.notify("The shared text contains no AO3 work link.")
            else openImport(reference)
            shareHandled(shared)
        }
    }
    BackHandler(enabled = page != null, onBack = ::closePage)
    BackHandler(enabled = !ao3ToolsOnly && page == null && currentTab != ShelfTab.Home) { tab = ShelfTab.Home.name }

    val useDarkTheme = when (settings.theme) {
        AppTheme.System -> isSystemInDarkTheme()
        AppTheme.Light -> false
        AppTheme.Dark -> true
    }
    FicShelfTheme(darkTheme = useDarkTheme) {
        Scaffold(
            topBar = {
                if (page != null || currentTab == ShelfTab.Library || currentTab == ShelfTab.Downloads) {
                    TopAppBar(
                        title = {
                            if (category == null) Text(when (page) {
                                "story" -> "Story details"
                                "import" -> "Import from AO3"
                                "collections" -> "Collections"
                                "statistics" -> "Reading statistics"
                                "storage" -> "Storage"
                                    else -> if (ao3ToolsOnly && currentTab == ShelfTab.Library) "Saved AO3 stories" else currentTab.label
                            })
                        },
                        navigationIcon = {
                            if (page != null) IconButton(onClick = ::closePage) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                        }
                    )
                }
            },
            bottomBar = {
                if (page == null) {
                    Surface(shape = CircleShape, shadowElevation = 3.dp, modifier = Modifier.navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp)) {
                        NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                            val destinations = if (ao3ToolsOnly) listOf(ShelfTab.Browse, ShelfTab.Library, ShelfTab.Downloads) else ShelfTab.entries
                            destinations.forEach { destination ->
                                NavigationBarItem(
                                    selected = destination == currentTab,
                                    onClick = { tab = destination.name },
                                    icon = { Icon(destination.icon, contentDescription = null) },
                                    label = { Text(if (ao3ToolsOnly && destination == ShelfTab.Library) "Saved AO3" else destination.label) }
                                )
                            }
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) }
        ) { insets ->
            Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
                    when (page) {
                        "import" -> key(importSession) {
                            ImportPage(
                                model,
                                initialUrl = importUrl,
                                openLibrary = { page = null; tab = ShelfTab.Library.name },
                                queued = { page = null; tab = ShelfTab.Downloads.name },
                            )
                        }
                        "story" -> {
                            val book = shelf.books.firstOrNull { it.record.id == storyId }
                            if (book != null) {
                                StoryPage(book, shelf, model, read = { read(book, it) }, removed = ::closePage)
                            } else {
                                Text("This story is unavailable.", modifier = Modifier.padding(24.dp))
                            }
                        }
                        "collections" -> CollectionsPage(shelf, model, ::showStory)
                        "statistics" -> StatisticsPage(shelf, ::showStory)
                        "storage" -> StoragePage(shelf, ::showStory)
                        else -> if (category != null) {
                            SettingsCategoryPage(category) {
                                when (category) {
                                    SettingsCategory.Updates -> AppUpdatesPanel()
                                    SettingsCategory.About -> AboutFicShelf()
                                    else -> ShelfSettingsCategory(category, settings, model::changeSettings, ::openUtility)
                                }
                            }
                        } else tabState.SaveableStateProvider(tab) {
                            when (currentTab) {
                                ShelfTab.Home -> HomePage(
                                    shelf, { openImport() }, ::showStory, { read(it) },
                                    browse = { tab = ShelfTab.Browse.name },
                                    library = { tab = ShelfTab.Library.name },
                                    downloads = { tab = ShelfTab.Downloads.name },
                                    statistics = { openUtility("statistics") },
                                )
                                ShelfTab.Browse -> BrowsePage(open = { openImport(it) }, importLink = if (ao3ToolsOnly) { { openImport() } } else null)
                                ShelfTab.Library -> LibraryPage(shelf, settings, model, { openImport() }, ::showStory,
                                    openPdf = { openPdf.launch(arrayOf("application/pdf")) },
                                    openCollections = { openUtility("collections") })
                                ShelfTab.Downloads -> DownloadsPage(shelf, model, ::showStory)
                                ShelfTab.Settings -> SettingsDirectory { page = "settings/" + it.name }
                            }
                        }
                    }
                }
            }
        }
    }
}
