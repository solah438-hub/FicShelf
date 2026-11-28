package com.eclipsevault.ficshelf.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class AppTheme(val label: String) { System("System"), Light("Light"), Dark("Dark") }
internal enum class ReadingTheme(val label: String) { Light("Light"), Sepia("Sepia"), Dark("Dark") }
internal enum class ShelfSort(val label: String) {
    Added("Recently added"), Read("Recently read"), Alphabetical("Alphabetical"),
    Words("Word count"), Progress("Reading progress")
}
internal enum class ReaderFont(val label: String) { Serif("Serif"), Sans("Sans serif"), Mono("Monospace") }
internal enum class ReaderAlignment(val label: String) { Start("Start"), Justify("Justify"), Center("Center") }

internal data class ShelfSettings(
    val theme: AppTheme = AppTheme.System,
    val readingTheme: ReadingTheme = ReadingTheme.Light,
    val grid: Boolean = true,
    val sort: ShelfSort = ShelfSort.Added,
    val wifiOnly: Boolean = false,
    val keepAwake: Boolean = false,
    val brightness: Float = -1f,
    val font: ReaderFont = ReaderFont.Serif,
    val alignment: ReaderAlignment = ReaderAlignment.Start,
    val size: Float = 1f,
    val lineHeight: Float = 1.5f,
    val paragraphSpacing: Float = 0.8f,
    val margins: Float = 1f,
)

internal class ShelfPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("shelf_settings", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(read())
    val settings = mutable.asStateFlow()

    @Synchronized
    fun change(update: (ShelfSettings) -> ShelfSettings) {
        val next = update(mutable.value)
        preferences.edit()
            .putString("theme", next.theme.name).putString("readingTheme", next.readingTheme.name)
            .putBoolean("grid", next.grid).putString("sort", next.sort.name)
            .putBoolean("wifiOnly", next.wifiOnly).putBoolean("awake", next.keepAwake)
            .putFloat("brightness", next.brightness).putString("font", next.font.name)
            .putString("alignment", next.alignment.name).putFloat("size", next.size)
            .putFloat("lineHeight", next.lineHeight).putFloat("paragraphSpacing", next.paragraphSpacing)
            .putFloat("margins", next.margins).apply()
        mutable.value = next
    }

    private fun read() = ShelfSettings(
        theme = enum("theme", AppTheme.System), readingTheme = enum("readingTheme", ReadingTheme.Light),
        grid = preferences.getBoolean("grid", true), sort = enum("sort", ShelfSort.Added),
        wifiOnly = preferences.getBoolean("wifiOnly", false), keepAwake = preferences.getBoolean("awake", false),
        brightness = preferences.getFloat("brightness", -1f), font = enum("font", ReaderFont.Serif),
        alignment = enum("alignment", ReaderAlignment.Start), size = preferences.getFloat("size", 1f),
        lineHeight = preferences.getFloat("lineHeight", 1.5f),
        paragraphSpacing = preferences.getFloat("paragraphSpacing", 0.8f),
        margins = preferences.getFloat("margins", 1f),
    )

    private inline fun <reified T : Enum<T>> enum(key: String, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == preferences.getString(key, null) } ?: fallback
}
