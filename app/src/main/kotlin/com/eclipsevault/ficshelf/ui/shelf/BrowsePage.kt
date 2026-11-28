package com.eclipsevault.ficshelf.ui.shelf

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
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
internal fun BrowsePage(open: (WorkReference) -> Unit, model: BrowseViewModel = viewModel()) {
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
            OutlinedTextField(
                input, { input = it.take(200) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Title, author, fandom, or tags") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() })
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(completeOnly, { completeOnly = !completeOnly }, label = { Text("Complete only") })
                Button(onClick = ::search, enabled = !state.loading) {
                    Text(if (input.isBlank() && !completeOnly) "Latest works" else "Search AO3")
                }
            }
        }
        if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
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
                SectionTitle(when {
                    request.query.isNotBlank() -> "Results for “" + request.query + "”"
                    request.completeOnly -> "Complete works"
                    else -> "Latest works"
                })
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
    Card(onClick = open, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(work.title, style = MaterialTheme.typography.titleMedium)
            Text(work.author, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (work.fandoms.isNotEmpty()) {
                Text(work.fandoms.joinToString(", "), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val details = listOf(work.rating, work.words.takeIf(String::isNotBlank)?.plus(" words").orEmpty(),
                work.chapters.takeIf(String::isNotBlank)?.plus(" chapters").orEmpty()).filter(String::isNotBlank)
            if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.labelMedium)
            if (work.summary.isNotBlank()) Text(work.summary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
