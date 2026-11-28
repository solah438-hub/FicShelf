package com.eclipsevault.ficshelf.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.eclipsevault.ficshelf.BuildConfig
import com.eclipsevault.ficshelf.ui.theme.ReadingPanel

internal enum class SettingsCategory(val title: String, val description: String, val icon: ImageVector) {
    Appearance("Appearance", "App theme", Icons.Default.Settings),
    Reader("Reader", "Typography, spacing, and brightness", Icons.AutoMirrored.Filled.List),
    Library("Library", "Layout, sorting, collections, and history", Icons.AutoMirrored.Filled.List),
    Downloads("Downloads", "Network preferences and storage", Icons.Default.KeyboardArrowDown),
    Updates("App updates", "Check for new versions", Icons.Default.Refresh),
    About("About FicShelf", "Version and credits", Icons.Default.Info),
}

@Composable
internal fun SettingsDirectory(open: (SettingsCategory) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SettingsHeading("Settings") }
        listOf(SettingsCategory.entries.take(4), SettingsCategory.entries.drop(4)).forEach { group ->
            item {
                ReadingPanel {
                    group.forEachIndexed { index, category ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
                        SettingsRow(category.title, category.description, category.icon) { open(category) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsCategoryPage(category: SettingsCategory, content: @Composable () -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SettingsHeading(category.title) }
        item { ReadingPanel(content = content) }
    }
}

@Composable
private fun SettingsHeading(title: String) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif)
    }
}

@Composable
internal fun SettingsRow(title: String, detail: String? = null, icon: ImageVector? = null, open: () -> Unit) {
    Surface(onClick = open, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(icon, null, Modifier.size(40.dp).padding(10.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun AboutFicShelf() {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("FicShelf", style = MaterialTheme.typography.headlineSmall)
        Text("Version ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Created by Ahmed Solah")
    }
}
