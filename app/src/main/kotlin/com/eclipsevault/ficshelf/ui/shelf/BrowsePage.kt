package com.eclipsevault.ficshelf.ui.shelf

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewModelScope
import com.eclipsevault.ficshelf.FicShelfApplication
import com.eclipsevault.ficshelf.source.BrowseRequest
import com.eclipsevault.ficshelf.source.BrowseResults
import com.eclipsevault.ficshelf.source.BrowseWork
import com.eclipsevault.ficshelf.source.SourceProblem
import com.eclipsevault.ficshelf.source.WorkReference
import com.eclipsevault.ficshelf.ui.theme.StoryCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class BrowseState(
    val requested: BrowseRequest? = null,
    val results: BrowseResults? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

internal class BrowseViewModel(application: Application) : AndroidViewModel(application) {
    private val source = (application as FicShelfApplication).source
    private val mutable = MutableStateFlow(BrowseState())
    val state = mutable.asStateFlow()

    fun loadLatestIfNeeded() {
        if (mutable.value.requested == null) search(BrowseRequest())
    }

    fun search(request: BrowseRequest) {
        val previous = mutable.value
        if (previous.loading) return
        val retained = previous.results?.takeIf {
            it.request.query == request.query && it.request.completeOnly == request.completeOnly
        }
        mutable.value = BrowseState(request, retained, loading = true)
        viewModelScope.launch {
            mutable.value = try {
                BrowseState(request, results = source.browse(request))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = (error as? SourceProblem)?.message ?: "Could not connect to AO3. Try again when you’re online."
                BrowseState(request, retained, error = message)
            }
        }
    }
}

@Composable
internal fun BrowsePage(open: (WorkReference) -> Unit, importLink: (() -> Unit)? = null, model: BrowseViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val browser = LocalUriHandler.current
    var input by rememberSaveable { mutableStateOf(state.requested?.query.orEmpty()) }
    var completeOnly by rememberSaveable { mutableStateOf(state.requested?.completeOnly ?: false) }
    var browserError by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val current = state.results
    var lastShownPage by rememberSaveable { mutableStateOf<String?>(null) }
    val pageKey = current?.request?.url()?.toString()
    LaunchedEffect(model) { model.loadLatestIfNeeded() }
    LaunchedEffect(pageKey) {
        if (pageKey != null && lastShownPage != pageKey) {
            if (lastShownPage != null) list.scrollToItem(0)
            lastShownPage = pageKey
        }
    }
    fun search() {
        focus.clearFocus()
        browserError = false
        model.search(BrowseRequest(input.trim(), completeOnly))
    }

    LazyColumn(state = list, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Browse AO3", style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif)
            if (importLink != null) TextButton(onClick = importLink) { Text("Import AO3 link or HTML file") }
        }
        item {
            OutlinedTextField(
                input, { input = it.take(200) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Search titles, fandoms, or tags") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() })
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                FilterChip(
                    selected = completeOnly,
                    onClick = { completeOnly = !completeOnly; search() },
                    enabled = !state.loading,
                    label = { Text("Complete only") },
                )
                if (input.isNotBlank()) TextButton(onClick = ::search, enabled = !state.loading) { Text("Search") }
                if (state.requested?.let { it.query.isNotBlank() || it.completeOnly } == true) {
                    TextButton(onClick = { input = ""; completeOnly = false; search() }, enabled = !state.loading) {
                        Text("Latest works")
                    }
                }
            }
        }
        if (state.loading) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current == null) Text(if (state.requested == BrowseRequest()) "Loading recent works…" else "Loading works…")
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        state.error?.let { error ->
            item {
                Text(error, color = MaterialTheme.colorScheme.error)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { state.requested?.let(model::search) }) { Text("Try again") }
                    TextButton(onClick = {
                        runCatching { browser.openUri((state.requested ?: BrowseRequest()).url().toString()) }
                            .onFailure { browserError = true }
                    }) { Text("Open on AO3") }
                }
                if (browserError) Text("No browser is available.")
            }
        }
        if (current != null) {
            item {
                val request = current.request
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            request.query.isNotBlank() -> "Results for “" + request.query + "”"
                            request.completeOnly -> "Complete works"
                            else -> "Latest works"
                        },
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    )
                    IconButton(onClick = { model.search(request) }, enabled = !state.loading) {
                        Icon(Icons.Default.Refresh, "Refresh works")
                    }
                }
            }
            if (current.works.isEmpty()) {
                item { EmptyCard("No matching works", "Try a different search or remove the filter.") }
            }
            items(current.works, key = { it.reference.id }) { work ->
                BrowseRow(work) { open(work.reference) }
            }
            if (current.request.page > 1 || current.hasNext) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(enabled = !state.loading && current.request.page > 1, onClick = {
                            model.search(current.request.copy(page = current.request.page - 1))
                        }) { Text("Previous") }
                        OutlinedButton(enabled = !state.loading && current.hasNext, onClick = {
                            model.search(current.request.copy(page = current.request.page + 1))
                        }) { Text("Next") }
                    }
                    Text("Page " + current.request.page, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun BrowseRow(work: BrowseWork, open: () -> Unit) {
    StoryCard(onClick = open, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(work.title, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Serif)
            Text("by " + work.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (work.fandoms.isNotEmpty()) {
                Text(work.fandoms.joinToString(", "), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val details = listOf(work.rating, work.words.takeIf(String::isNotBlank)?.plus(" words").orEmpty(),
                work.chapters.takeIf(String::isNotBlank)?.plus(" chapters").orEmpty()).filter(String::isNotBlank)
            if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.labelMedium)
            if (work.summary.isNotBlank()) Text(work.summary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
