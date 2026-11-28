package com.eclipsevault.ficshelf.ui.shelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eclipsevault.ficshelf.library.AppTheme
import com.eclipsevault.ficshelf.library.ReaderAlignment
import com.eclipsevault.ficshelf.library.ReaderFont
import com.eclipsevault.ficshelf.library.ReadingTheme
import com.eclipsevault.ficshelf.library.ShelfSettings
import com.eclipsevault.ficshelf.library.ShelfSort
import com.eclipsevault.ficshelf.ui.settings.SettingsCategory
import com.eclipsevault.ficshelf.ui.settings.SettingsRow
import kotlin.math.roundToInt

@Composable
internal fun ShelfSettingsCategory(
    category: SettingsCategory,
    settings: ShelfSettings, change: ((ShelfSettings) -> ShelfSettings) -> Unit,
    open: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (category) {
            SettingsCategory.Appearance -> SettingsChoices("App theme", AppTheme.entries.map { it.label }, settings.theme.label) { label ->
                change { it.copy(theme = AppTheme.entries.first { theme -> theme.label == label }) }
            }
            SettingsCategory.Reader -> ReaderPreferencesPanel(settings, change)
            SettingsCategory.Library -> {
                Toggle("Use grid layout", settings.grid) { value -> change { it.copy(grid = value) } }
                SettingsChoices("Default sorting", ShelfSort.entries.map { it.label }, settings.sort.label) { label ->
                    change { it.copy(sort = ShelfSort.entries.first { sort -> sort.label == label }) }
                }
                SettingsRow("Manage collections") { open("collections") }
                SettingsRow("Reading statistics") { open("statistics") }
            }
            SettingsCategory.Downloads -> {
                Toggle("Unmetered downloads only", settings.wifiOnly) { value -> change { it.copy(wifiOnly = value) } }
                SettingsRow("Storage information") { open("storage") }
            }
            SettingsCategory.Updates, SettingsCategory.About -> Unit
        }
    }
}

@Composable
internal fun ReaderPreferencesPanel(settings: ShelfSettings, change: ((ShelfSettings) -> ShelfSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsChoices("Page color", ReadingTheme.entries.map { it.label }, settings.readingTheme.label) { label ->
            change { it.copy(readingTheme = ReadingTheme.entries.first { theme -> theme.label == label }) }
        }
        ReaderSlider("Font size · ${(settings.size * 100).roundToInt()}%", settings.size, 0.75f..2f) { value ->
            change { it.copy(size = value) }
        }
        SettingsChoices("Font family", ReaderFont.entries.map { it.label }, settings.font.label) { label ->
            change { it.copy(font = ReaderFont.entries.first { font -> font.label == label }) }
        }
        SettingsChoices("Text alignment", ReaderAlignment.entries.map { it.label }, settings.alignment.label) { label ->
            change { it.copy(alignment = ReaderAlignment.entries.first { align -> align.label == label }) }
        }
        ReaderSlider("Line spacing", settings.lineHeight, 1.15f..2.3f) { value -> change { it.copy(lineHeight = value) } }
        ReaderSlider("Paragraph spacing", settings.paragraphSpacing, 0f..2f) { value -> change { it.copy(paragraphSpacing = value) } }
        ReaderSlider("Page margins", settings.margins, 0.5f..2.2f) { value -> change { it.copy(margins = value) } }
        Toggle("Use system brightness", settings.brightness < 0f) { value -> change { it.copy(brightness = if (value) -1f else 0.6f) } }
        if (settings.brightness >= 0f) {
            ReaderSlider("Screen brightness", settings.brightness, 0.08f..1f) { value -> change { it.copy(brightness = value) } }
        }
        Toggle("Keep Screen On", settings.keepAwake) { value -> change { it.copy(keepAwake = value) } }
    }
}

@Composable
internal fun SettingsChoices(label: String, values: List<String>, selected: String, choose: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            values.forEach { item -> FilterChip(item == selected, { choose(item) }, label = { Text(item) }) }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = change)
    }
}

@Composable
private fun ReaderSlider(label: String, value: Float, limits: ClosedFloatingPointRange<Float>, change: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Slider(value = value.coerceIn(limits), onValueChange = change, valueRange = limits)
    }
}
