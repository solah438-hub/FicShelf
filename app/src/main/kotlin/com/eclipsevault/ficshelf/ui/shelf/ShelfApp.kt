package com.eclipsevault.ficshelf.ui.shelf

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eclipsevault.ficshelf.library.AppTheme
import com.eclipsevault.ficshelf.library.ShelfBook
import com.eclipsevault.ficshelf.reader.PdfActivity
import com.eclipsevault.ficshelf.reader.ReaderActivity
import com.eclipsevault.ficshelf.ui.settings.SettingsScreen
import com.eclipsevault.ficshelf.ui.theme.FicShelfTheme

private enum class ShelfTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Default.Home), Library("Library", Icons.AutoMirrored.Filled.List),
    Downloads("Downloads", Icons.Default.KeyboardArrowDown), Settings("Settings", Icons.Default.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShelfApp(model: ShelfViewModel = viewModel()) {
    val shelf by model.data.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(ShelfTab.Home.name) }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var storyId by rememberSaveable { mutableStateOf<String?>(null) }
    var previousPage by rememberSaveable { mutableStateOf<String?>(null) }
    val currentTab = ShelfTab.valueOf(tab)

    fun showStory(book: ShelfBook) {
        previousPage = page
        storyId = book.record.id
        page = "story"
    }
    fun closePage() {
        page = if (page == "story") previousPage else null
        previousPage = null
    }
    fun openImport() {
        model.clearPreview()
        page = "import"
    }
    fun read(book: ShelfBook, chapter: String? = null) {
        context.startActivity(ReaderActivity.open(context, book.record.id, chapter))
    }

    val openPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let { uri ->
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            context.startActivity(PdfActivity.open(context, uri))
        }
    }

    LaunchedEffect(model) { model.notices.collect { snackbar.showSnackbar(it) } }
    BackHandler(enabled = page != null, onBack = ::closePage)
    BackHandler(enabled = page == null && currentTab != ShelfTab.Home) { tab = ShelfTab.Home.name }

    val useDarkTheme = when (settings.theme) {
        AppTheme.System -> isSystemInDarkTheme()
        AppTheme.Light -> false
        AppTheme.Dark -> true
    }
    FicShelfTheme(darkTheme = useDarkTheme) {
        Scaffold(
            topBar = {
                if (currentTab != ShelfTab.Settings || page != null) {
                    TopAppBar(
                        title = { Text(when (page) {
                            "story" -> "Story details"
                            "import" -> "Import from AO3"
                            "collections" -> "Collections"
                            "statistics" -> "Reading statistics"
                            "storage" -> "Storage"
                            else -> if (currentTab == ShelfTab.Home) "FicShelf" else currentTab.label
                        }) },
                        navigationIcon = {
                            if (page != null) TextButton(onClick = ::closePage) { Text("Back") }
                        }
                    )
                }
            },
            bottomBar = {
                if (page == null) {
                    Surface(shape = CircleShape, shadowElevation = 3.dp, modifier = Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
                        NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
                            ShelfTab.entries.forEach { destination ->
                                NavigationBarItem(
                                    selected = destination == currentTab,
                                    onClick = { tab = destination.name },
                                    icon = { Icon(destination.icon, contentDescription = null) },
                                    label = { Text(destination.label) }
                                )
                            }
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) }
        ) { insets ->
            Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
                when (page) {
                    "import" -> ImportPage(
                        model,
                        openLibrary = { page = null; tab = ShelfTab.Library.name },
                        queued = { page = null; tab = ShelfTab.Downloads.name },
                    )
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
                    else -> when (currentTab) {
                        ShelfTab.Home -> HomePage(shelf, ::openImport, ::showStory, { read(it) }) { page = "statistics" }
                        ShelfTab.Library -> LibraryPage(shelf, settings, model, ::openImport, ::showStory,
                            openPdf = { openPdf.launch(arrayOf("application/pdf")) },
                            openCollections = { page = "collections" })
                        ShelfTab.Downloads -> DownloadsPage(shelf, model, ::showStory)
                        ShelfTab.Settings -> SettingsScreen(beforeAbout = {
                            ShelfSettingsPanel(
                                settings, model::changeSettings,
                                storage = { page = "storage" },
                                collections = { page = "collections" },
                                statistics = { page = "statistics" },
                            )
                            HorizontalDivider()
                        })
                    }
                }
            }
        }
    }
}
