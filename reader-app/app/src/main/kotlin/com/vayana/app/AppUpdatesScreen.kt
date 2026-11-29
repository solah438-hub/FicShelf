package com.vayana.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.eclipsevault.ficshelf.ui.settings.AppUpdatesPanel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppUpdatesScreen(back: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("App updates") },
            navigationIcon = { TextButton(onClick = back) { Text("Back") } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) { AppUpdatesPanel() }
    }
}
