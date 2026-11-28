package com.eclipsevault.ficshelf.ui.shelf

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsevault.ficshelf.library.Bookshelf
import com.eclipsevault.ficshelf.library.DownloadRecord
import com.eclipsevault.ficshelf.library.DownloadStatus
import com.eclipsevault.ficshelf.library.ShelfBook
import com.eclipsevault.ficshelf.library.ShelfSettings
import com.eclipsevault.ficshelf.library.ShelfSort
import com.eclipsevault.ficshelf.ui.theme.ReadingPanel
import com.eclipsevault.ficshelf.ui.theme.StoryCard
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

@Composable
internal fun HomePage(
    shelf: Bookshelf, import: () -> Unit, show: (ShelfBook) -> Unit,
    read: (ShelfBook) -> Unit, browse: () -> Unit, library: () -> Unit,
    downloads: () -> Unit, statistics: () -> Unit,
) {
    val recent = shelf.books.filter { it.position != null }.sortedByDescending { it.position?.lastOpened }
    val resume = recent.firstOrNull { it.position?.completed == false }
    val active = shelf.downloads.count { it.status in DownloadStatus.active }
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, top = 24.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text("FicShelf", style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif)
        }
        item {
            val colors = MaterialTheme.colorScheme
            Surface(shape = RoundedCornerShape(26.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (resume == null) {
                        Text("Find your next story", style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Serif)
                        Text("Browse AO3 and save stories to read offline.")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = browse) { Text("Browse AO3") }
                            TextButton(onClick = import) { Text("Import a link") }
                        }
                    } else {
                        Text("Continue reading", style = MaterialTheme.typography.labelLarge)
                        Text(resume.metadata.title, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Serif,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text("by " + resume.metadata.author, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val progress = (resume.position?.progress ?: 0.0).toFloat().coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text(bookStatus(resume), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Button(onClick = { read(resume) }) { Text("Resume reading") }
                    }
                }
            }
        }
        if (resume != null) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = browse) { Text("Browse AO3") }
                OutlinedButton(onClick = import) { Text("Import a link") }
            }
        }
        if (shelf.books.isNotEmpty()) item {
            BookRail("Recently added", shelf.books.sortedByDescending { it.record.addedAt }, show, library)
        }
        val history = recent.filter { it.record.id != resume?.record?.id }
        if (history.isNotEmpty()) item { BookRail("Recently read", history, show) }
        val favorites = shelf.books.filter { it.record.favorite }
        if (favorites.isNotEmpty()) item { BookRail("Favorites", favorites, show) }
        if (active > 0 || shelf.books.isNotEmpty()) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (active > 0) TextButton(onClick = downloads) { Text("Downloads ($active active)") }
                if (shelf.books.isNotEmpty()) TextButton(onClick = statistics) { Text("Reading statistics") }
            }
        }
    }
}

@Composable
private fun BookRail(title: String, books: List<ShelfBook>, show: (ShelfBook) -> Unit, viewAll: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Serif)
            if (viewAll != null) TextButton(onClick = viewAll) { Text("View Library") }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(books.take(10), key = { it.record.id }) { book ->
                BookTile(book, Modifier.size(width = 154.dp, height = 174.dp)) { show(book) }
            }
        }
    }
}

private enum class ShelfFilter(val label: String) {
    All("All stories"), Reading("Reading"), NotStarted("Not started"), Complete("Completed"), Favorites("Favorites")
}

@Composable
internal fun LibraryPage(
    shelf: Bookshelf, settings: ShelfSettings, model: ShelfViewModel, import: () -> Unit,
    show: (ShelfBook) -> Unit, openPdf: () -> Unit, openCollections: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(ShelfFilter.All.name) }
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    val filter = ShelfFilter.valueOf(filterName)
    val matching = shelf.books.filter { book ->
        val matches = when (filter) {
            ShelfFilter.All -> true
            ShelfFilter.Reading -> book.position != null && !book.position.completed
            ShelfFilter.NotStarted -> book.position == null
            ShelfFilter.Complete -> book.position?.completed == true
            ShelfFilter.Favorites -> book.record.favorite
        }
        val search = book.metadata
        matches && (text.isBlank() || (listOf(search.title, search.author) + search.fandoms + search.tags)
            .any { it.contains(text.trim(), ignoreCase = true) })
    }
    val sorted = when (settings.sort) {
        ShelfSort.Added -> matching.sortedByDescending { it.record.addedAt }
        ShelfSort.Read -> matching.sortedByDescending { it.position?.lastOpened ?: 0 }
        ShelfSort.Alphabetical -> matching.sortedBy { it.metadata.title.lowercase() }
        ShelfSort.Words -> matching.sortedByDescending { it.metadata.words }
        ShelfSort.Progress -> matching.sortedByDescending { it.position?.progress ?: 0.0 }
    }

    LazyColumn(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Search your Library") }, singleLine = true)
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalButton(onClick = import) { Text("Import") }
                TextButton(onClick = openCollections) { Text("Collections") }
                TextButton(onClick = openPdf) { Text("Open PDF") }
                TextButton(onClick = { model.changeSettings { it.copy(grid = !it.grid) } }) {
                    Text(if (settings.grid) "List view" else "Grid view")
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ShelfFilter.entries) { category ->
                    FilterChip(filter == category, { filterName = category.name }, label = { Text(category.label) })
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val count = sorted.size
                Text(if (count == 1) "1 story" else "$count stories", Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                Box {
                    TextButton(onClick = { sortOpen = true }) { Text(settings.sort.label) }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        ShelfSort.entries.forEach { sort ->
                            DropdownMenuItem(text = { Text(sort.label) }, onClick = {
                                model.changeSettings { it.copy(sort = sort) }
                                sortOpen = false
                            })
                        }
                    }
                }
            }
        }
        if (sorted.isEmpty()) item {
            EmptyCard(
                if (shelf.books.isEmpty()) "Your Library is empty" else "No matching stories",
                if (shelf.books.isEmpty()) "Downloaded stories will appear here." else "Change the search or filter."
            )
        }
        if (settings.grid) {
            items(sorted.chunked(2), key = { row -> row.first().record.id }) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { book -> BookTile(book, Modifier.weight(1f).height(180.dp)) { show(book) } }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        } else {
            items(sorted, key = { it.record.id }) { book -> BookRow(book) { show(book) } }
        }
    }
}

@Composable
internal fun DownloadsPage(shelf: Bookshelf, model: ShelfViewModel, show: (ShelfBook) -> Unit) {
    val groups = listOf(
        "Active" to shelf.downloads.filter { it.status in DownloadStatus.active },
        "Completed" to shelf.downloads.filter { it.status == DownloadStatus.Complete },
        "Failed" to shelf.downloads.filter { it.status == DownloadStatus.Failed },
        "Cancelled" to shelf.downloads.filter { it.status == DownloadStatus.Cancelled },
    )
    LazyColumn(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (shelf.downloads.isEmpty()) item { EmptyCard("No downloads", "Story downloads and retries appear here.") }
        groups.forEach { (title, group) ->
            if (group.isNotEmpty()) item { SectionTitle(title) }
            items(group, key = { it.id }) { row ->
                val book = shelf.books.firstOrNull { it.record.id == row.storyId }
                DownloadRow(row, { model.cancel(row.id) }, { model.retry(row) }, book?.let { { show(it) } })
            }
        }
    }
}

@Composable
private fun DownloadRow(row: DownloadRecord, cancel: () -> Unit, retry: () -> Unit, open: (() -> Unit)?) {
    val context = LocalContext.current
    ReadingPanel {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(row.title, style = MaterialTheme.typography.titleMedium)
            Text(row.status, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (row.status == DownloadStatus.Downloading) {
                if (row.total > 0) {
                    LinearProgressIndicator(
                        progress = { (row.bytes.toFloat() / row.total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(Formatter.formatShortFileSize(context, row.bytes))
            }
            row.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            when (row.status) {
                in DownloadStatus.active -> TextButton(onClick = cancel) { Text("Cancel") }
                DownloadStatus.Failed, DownloadStatus.Cancelled -> TextButton(onClick = retry) { Text("Retry") }
                DownloadStatus.Complete -> open?.let { TextButton(onClick = it) { Text("Open in Library") } }
            }
        }
    }
}

@Composable
internal fun BookRow(book: ShelfBook, click: () -> Unit) {
    StoryCard(onClick = click, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Cover(book.metadata.title, Modifier.size(48.dp, 64.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(book.metadata.title, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(book.metadata.author, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (book.metadata.fandoms.isNotEmpty()) {
                    Text(book.metadata.fandoms.joinToString(", "), style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(bookStatus(book), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun BookTile(book: ShelfBook, modifier: Modifier, click: () -> Unit) {
    StoryCard(onClick = click, modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Cover(book.metadata.title, Modifier.size(44.dp, 56.dp))
            Text(book.metadata.title, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(book.metadata.author, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(bookStatus(book), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun Cover(title: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val palette = when ((title.hashCode() and Int.MAX_VALUE) % 3) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Box(
        modifier.clip(RoundedCornerShape(topStart = 5.dp, topEnd = 11.dp, bottomEnd = 11.dp, bottomStart = 5.dp))
            .background(Brush.horizontalGradient(listOf(palette.second.copy(alpha = .33f), palette.first, palette.first),
                startX = 0f, endX = 24f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "F",
            style = MaterialTheme.typography.headlineMedium,
            color = palette.second,
            fontFamily = FontFamily.Serif
        )
    }
}

@Composable
internal fun EmptyCard(title: String, message: String) {
    ReadingPanel {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SectionTitle(title: String) = Text(title, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Serif)

private fun bookStatus(book: ShelfBook): String {
    val position = book.position
    val chapters = "${book.metadata.publishedChapters} ch."
    return when {
        position?.completed == true -> "Completed · $chapters"
        position != null -> {
            val active = book.record.chapterList().find { it.href == position.chapter.substringAfterLast('/') }
            listOfNotNull("${(position.progress * 100).toInt()}% read", active?.title ?: chapters).joinToString(" · ")
        }
        else -> "$chapters · ${NumberFormat.getIntegerInstance().format(book.metadata.words)} words"
    }
}

@Composable
internal fun StatisticsPage(shelf: Bookshelf, show: (ShelfBook) -> Unit) {
    val history = shelf.books.filter { it.position != null }.sortedByDescending { it.position?.lastOpened }
    val total = shelf.books.sumOf { it.position?.seconds ?: 0 }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ReadingPanel {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatRow("Stories completed", history.count { it.position?.completed == true }.toString())
                    StatRow("Currently reading", history.count { it.position?.completed == false }.toString())
                    StatRow("Words in Library", NumberFormat.getIntegerInstance().format(shelf.books.sumOf { it.metadata.words }))
                    StatRow("Reading time", "${total / 3600} h ${total % 3600 / 60} min")
                }
            }
        }
        if (history.isNotEmpty()) item { SectionTitle("Reading history") }
        items(history, key = { it.record.id }) { book ->
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                BookRow(book) { show(book) }
                Text(DateFormat.getDateTimeInstance().format(Date(book.position?.lastOpened ?: 0)),
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
internal fun StoragePage(shelf: Bookshelf, show: (ShelfBook) -> Unit) {
    val context = LocalContext.current
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ReadingPanel {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionTitle(Formatter.formatFileSize(context, shelf.books.sumOf { it.record.fileBytes }))
                    Text("${shelf.books.size} stories in app storage", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(shelf.books.sortedByDescending { it.record.fileBytes }, key = { it.record.id }) { book ->
            Row(Modifier.fillMaxWidth().clickable { show(book) }.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(book.metadata.title, modifier = Modifier.weight(1f))
                Text(Formatter.formatShortFileSize(context, book.record.fileBytes))
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}
