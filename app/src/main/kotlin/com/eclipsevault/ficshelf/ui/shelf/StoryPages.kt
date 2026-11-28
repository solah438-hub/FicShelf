package com.eclipsevault.ficshelf.ui.shelf

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eclipsevault.ficshelf.library.Bookshelf
import com.eclipsevault.ficshelf.library.CollectionRecord
import com.eclipsevault.ficshelf.library.ShelfBook
import com.eclipsevault.ficshelf.library.WorkMetadata
import com.eclipsevault.ficshelf.reader.PdfOptions
import com.eclipsevault.ficshelf.ui.theme.ReadingPanel
import com.eclipsevault.ficshelf.ui.theme.StoryCard
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

@Composable
internal fun ImportPage(model: ShelfViewModel, initialUrl: String, openLibrary: () -> Unit, queued: () -> Unit) {
    val state by model.preview.collectAsStateWithLifecycle()
    val epub by model.directEpub.state.collectAsStateWithLifecycle()
    val savingFile = epub is DirectEpubState.Preparing || epub is DirectEpubState.Ready || epub == DirectEpubState.Saving
    val saveEpub = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/epub+zip")) {
        model.directEpub.choose(it)
    }
    val browser = LocalUriHandler.current
    val focus = LocalFocusManager.current
    var input by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var showLinkForm by rememberSaveable(initialUrl) { mutableStateOf(initialUrl.isBlank()) }
    fun requestPreview() {
        if (input.isBlank() || state == PreviewState.Loading || savingFile) return
        focus.clearFocus()
        model.findWork(input)
    }
    val openHtml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { model.importHtml(it) }
    }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        if (showLinkForm || state == PreviewState.Idle) item {
          ReadingPanel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; model.clearPreview() },
                label = { Text("AO3 work URL") },
                supportingText = { Text("Paste the link to a work or one of its chapters.") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = state != PreviewState.Loading && !savingFile,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { requestPreview() })
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = ::requestPreview, enabled = input.isNotBlank() && state != PreviewState.Loading && !savingFile) {
                    Text("Preview story")
                }
                TextButton(enabled = state != PreviewState.Loading && !savingFile, onClick = {
                    focus.clearFocus()
                    openHtml.launch(arrayOf("text/html", "application/xhtml+xml", "application/octet-stream"))
                }) { Text("Import an AO3 HTML file") }
            }
            }
          }
        }
        when (val result = state) {
            PreviewState.Idle, is PreviewState.NeedsConsent -> Unit
            is PreviewState.Saved -> item {
                Column {
                    Text(result.message)
                    TextButton(onClick = openLibrary) { Text("Open Library") }
                }
            }
            PreviewState.Loading -> item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text("Loading story preview…")
                }
            }
            is PreviewState.Problem -> item {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(result.message, color = MaterialTheme.colorScheme.error)
                    result.reference?.let { reference ->
                        TextButton(onClick = {
                            runCatching { browser.openUri(reference.url) }.onFailure { model.notify("Install a browser to open AO3.") }
                        }) { Text("Open work on AO3") }
                    }
                }
            }
            is PreviewState.Found -> item {
                val preview = result.work
                Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    StoryHeading(preview.metadata)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { model.queue(preview); queued() }, enabled = preview.assetUrl != null && !savingFile) {
                            Text("Download to Library")
                        }
                        OutlinedButton(onClick = { model.directEpub.prepare(preview) }, enabled = preview.assetUrl != null && !savingFile) {
                            Text("Download EPUB")
                        }
                    }
                    when (val export = epub) {
                        DirectEpubState.Idle -> Unit
                        is DirectEpubState.Preparing -> {
                            Text(if (export.total > 0 && export.bytes >= export.total) "Preparing EPUB…" else "Downloading EPUB…")
                            if (export.total > 0 && export.bytes < export.total) {
                                LinearProgressIndicator(progress = { (export.bytes.toFloat() / export.total).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth())
                            } else LinearProgressIndicator(Modifier.fillMaxWidth())
                            TextButton(onClick = model.directEpub::cancel) { Text("Cancel EPUB download") }
                        }
                        is DirectEpubState.Ready -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { saveEpub.launch(safeFileTitle(export.title) + ".epub") }) {
                                Text("Save EPUB file")
                            }
                            TextButton(onClick = model.directEpub::cancel) { Text("Discard download") }
                        }
                        DirectEpubState.Saving -> Text("Saving EPUB…")
                        is DirectEpubState.Problem -> Text(export.message, color = MaterialTheme.colorScheme.error)
                    }
                    if (preview.assetUrl == null) Text("AO3 has no HTML download available for this work.")
                    MetadataPanel(preview.metadata)
                }
            }
        }
        if (!showLinkForm && state != PreviewState.Idle && state != PreviewState.Loading) item {
            TextButton(enabled = !savingFile, onClick = { showLinkForm = true }) { Text("Use a different link") }
        }
    }
    (state as? PreviewState.NeedsConsent)?.let { gated ->
        AdultContentDialog(model::clearPreview) { model.confirmPreview(gated.prompt) }
    }
}

@Composable
internal fun StoryPage(
    book: ShelfBook, shelf: Bookshelf, model: ShelfViewModel,
    read: (String?) -> Unit, removed: () -> Unit,
) {
    val story = book.record
    val state by model.updates.collectAsStateWithLifecycle()
    val browser = LocalUriHandler.current
    var confirmRemoval by rememberSaveable { mutableStateOf(false) }
    var manageCollections by rememberSaveable { mutableStateOf(false) }
    var configurePdf by rememberSaveable { mutableStateOf(false) }
    var includeMetadata by rememberSaveable { mutableStateOf(false) }
    var margin by rememberSaveable { mutableStateOf(48) }
    var confirmRefresh by rememberSaveable { mutableStateOf(false) }
    var storyActions by rememberSaveable { mutableStateOf(false) }
    var showMetadata by rememberSaveable { mutableStateOf(false) }
    val outputName = safeFileTitle(book.metadata.title)
    val epub = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/epub+zip")) {
        it?.let { uri -> model.export(book, uri) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) {
        it?.let { uri -> model.export(book, uri, PdfOptions(margin, includeMetadata)) }
    }

    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item { StoryHeading(book.metadata) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { read(null) }) { Text(if (book.position == null) "Read" else "Continue reading") }
                FilledTonalButton(onClick = { model.favorite(story.id) }) {
                    Text(if (story.favorite) "Remove favorite" else "Favorite")
                }
                androidx.compose.foundation.layout.Box {
                    TextButton(onClick = { storyActions = true }) { Text("Story actions") }
                    DropdownMenu(expanded = storyActions, onDismissRequest = { storyActions = false }) {
                        listOf<Pair<String, () -> Unit>>(
                            "Manage collections" to { manageCollections = true },
                            "Open on AO3" to { browser.openUri(story.sourceUrl) },
                            "Export EPUB" to { epub.launch("$outputName.epub") },
                            "Export PDF" to { configurePdf = true },
                            "Check for story updates" to { model.checkForStoryUpdate(book) },
                            "Remove from Library" to { confirmRemoval = true },
                        ).forEach { (label, action) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                storyActions = false
                                action()
                            })
                        }
                    }
                }
            }
        }
        when (val result = state[story.id]) {
            StoryUpdate.Checking -> item { Text("Checking AO3…") }
            is StoryUpdate.NeedsConsent -> Unit
            is StoryUpdate.Current -> item {
                Column {
                    Text("No changes were found on AO3.")
                    if (result.work.assetUrl != null) {
                        FilledTonalButton(onClick = { confirmRefresh = true }) { Text("Refresh offline copy") }
                    }
                }
            }
            is StoryUpdate.Problem -> item { Text(result.message, color = MaterialTheme.colorScheme.error) }
            is StoryUpdate.Found -> item {
                Column {
                    Text("An update is available. AO3 lists ${result.work.metadata.publishedChapters} published chapters.")
                    FilledTonalButton(onClick = { confirmRefresh = true }, enabled = result.work.assetUrl != null) {
                        Text("Update saved story")
                    }
                    if (result.work.assetUrl == null) Text("AO3 has no HTML download available.")
                }
            }
            null -> Unit
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val progress = book.position
                if (progress != null) {
                    Text("Reading progress · ${(progress.progress * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                    LinearProgressIndicator(progress = { progress.progress.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
                if (book.metadata.summary.isNotBlank()) {
                    SectionTitle("Summary")
                    Text(book.metadata.summary)
                }
                TextButton(onClick = { showMetadata = !showMetadata }) {
                    Text(if (showMetadata) "Hide story information" else "Story information")
                }
                if (showMetadata) {
                Text("Downloaded ${DateFormat.getDateTimeInstance().format(Date(story.downloadedAt))}",
                    style = MaterialTheme.typography.bodySmall)
                    MetadataPanel(book.metadata, includeSummary = false)
                }
            }
        }
        item { SectionTitle("Chapters") }
        items(story.chapterList(), key = { it.key }) { chapter ->
            StoryCard(onClick = { read(chapter.href) }, modifier = Modifier.fillMaxWidth()) {
                Text(chapter.title, modifier = Modifier.fillMaxWidth().padding(15.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
    }

    if (confirmRemoval) {
        ConfirmDialog(
            "Remove this story?", "This deletes the offline copy, bookmarks, and reading progress for this story.",
            "Remove", { confirmRemoval = false }, { model.remove(story.id); removed(); confirmRemoval = false }
        )
    }
    (state[story.id] as? StoryUpdate.NeedsConsent)?.let { gated ->
        AdultContentDialog({ model.dismissUpdateConsent(story.id) }) {
            model.checkForStoryUpdate(book, gated.prompt)
        }
    }
    val replacement = when (val result = state[story.id]) {
        is StoryUpdate.Found -> result.work
        is StoryUpdate.Current -> result.work
        else -> null
    }
    if (confirmRefresh && replacement != null) {
        ConfirmDialog(
            "Replace the offline copy?", "FicShelf will keep your current copy until the new download is complete.",
            "Replace copy", { confirmRefresh = false }, { model.queue(replacement, update = true); confirmRefresh = false }
        )
    }
    if (manageCollections) {
        AlertDialog(
            onDismissRequest = { manageCollections = false },
            title = { Text("Add to collections") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (shelf.collections.isEmpty()) Text("Create a collection from the Library first.")
                    shelf.collections.forEach { collection ->
                        val member = shelf.memberships.any { it.storyId == story.id && it.collectionId == collection.id }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(member, { model.setMembership(story.id, collection.id, it) })
                            Text(collection.name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { manageCollections = false }) { Text("Done") } }
        )
    }
    if (configurePdf) {
        AlertDialog(
            onDismissRequest = { configurePdf = false },
            title = { Text("PDF export") },
            text = {
                Column {
                    SettingsChoices("Page margins", listOf("Narrow", "Normal", "Wide"),
                        if (margin < 48) "Narrow" else if (margin > 48) "Wide" else "Normal") {
                        margin = when (it) { "Narrow" -> 30; "Wide" -> 72; else -> 48 }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(includeMetadata, { includeMetadata = it })
                        Text("Include metadata on the title page")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { configurePdf = false; pdf.launch("$outputName.pdf") }) { Text("Choose file") } },
            dismissButton = { TextButton(onClick = { configurePdf = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun StoryHeading(metadata: WorkMetadata) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Cover(metadata.title, Modifier.size(62.dp, 83.dp))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
            Text(metadata.title, style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif)
            Text(metadata.author, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MetadataPanel(metadata: WorkMetadata, includeSummary: Boolean = true) {
    ReadingPanel {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (includeSummary && metadata.summary.isNotBlank()) {
            SectionTitle("Summary")
            Text(metadata.summary)
            HorizontalDivider()
        }
        MetadataText("Fandoms", metadata.fandoms.joinToString(", "))
        MetadataText("Rating", metadata.rating)
        MetadataText("Warnings", metadata.warnings.joinToString(", "))
        MetadataText("Language", metadata.language)
        MetadataText("Words", NumberFormat.getIntegerInstance().format(metadata.words))
        MetadataText("Chapters", "${metadata.publishedChapters} / ${metadata.totalChapters ?: "?"}")
        MetadataText("Publication status", if (metadata.isComplete) "Complete" else "Ongoing")
        MetadataText("Published", metadata.published)
        MetadataText("Last updated", metadata.updated)
        MetadataText("Series", metadata.series.joinToString(", "))
        MetadataText("Relationships", metadata.relationships.joinToString(", "))
        MetadataText("Characters", metadata.characters.joinToString(", "))
        MetadataText("Tags", metadata.tags.joinToString(", "))
      }
    }
}

@Composable
private fun MetadataText(label: String, value: String) {
    if (value.isNotBlank()) {
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun CollectionsPage(shelf: Bookshelf, model: ShelfViewModel, show: (ShelfBook) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    val collection = shelf.collections.find { it.id == selected }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Button(onClick = { name = ""; editing = 0L }) { Text("New collection") }
        }
        if (shelf.collections.isEmpty()) {
            item { EmptyCard("No collections", "Create a collection to organize stories.") }
        }
        items(shelf.collections, key = { it.id }) { row ->
            CollectionRow(row, selected == row.id, { selected = if (selected == row.id) null else row.id },
                { name = row.name; editing = row.id }, { deleting = row.id })
        }
        if (collection != null) {
            val memberIds = shelf.memberships.filter { it.collectionId == collection.id }.map { it.storyId }.toSet()
            val books = shelf.books.filter { it.record.id in memberIds }
            item { SectionTitle(collection.name) }
            if (books.isEmpty()) item { Text("Open a story’s details to add it to this collection.") }
            items(books, key = { it.record.id }) { book ->
                Column {
                    BookRow(book) { show(book) }
                    TextButton(onClick = { model.setMembership(book.record.id, collection.id, false) }) {
                        Text("Remove from collection")
                    }
                }
            }
        }
    }
    editing?.let { id ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (id == 0L) "New collection" else "Rename collection") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    model.saveCollection(name, id.takeUnless { it == 0L }); editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
    deleting?.let { id ->
        ConfirmDialog("Delete collection?", "The stories will stay in your Library.", "Delete",
            { deleting = null }, { model.removeCollection(id); deleting = null })
    }
}

@Composable
private fun CollectionRow(collection: CollectionRecord, selected: Boolean, select: () -> Unit, rename: () -> Unit, delete: () -> Unit) {
    ReadingPanel {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            FilterChip(selected, select, label = { Text(collection.name) })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                TextButton(onClick = rename) { Text("Rename") }
                TextButton(onClick = delete) { Text("Delete") }
            }
        }
    }
}

@Composable
private fun ConfirmDialog(title: String, message: String, action: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = confirm) { Text(action) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AdultContentDialog(dismiss: () -> Unit, continueToWork: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Adult content on AO3") },
        text = { Text("AO3 asks whether you want to view this work. Continue only if you want to see its preview.") },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        confirmButton = { TextButton(onClick = continueToWork) { Text("Continue to preview") } }
    )
}

private fun safeFileTitle(title: String): String =
    title.filterNot(Char::isISOControl).replace(Regex("""[\\/:*?"<>|]+"""), "_")
        .trim().take(100).ifBlank { "Story" }
