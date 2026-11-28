/*
 * Copyright 2026 The Android Open Source Project
 * Licensed under the Apache License, Version 2.0.
 * See licenses/Apache-2.0.txt.
 */
package com.eclipsevault.ficshelf.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF205B4C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7EBE1),
    onPrimaryContainer = Color(0xFF103D32),
    secondary = Color(0xFF49625A),
    secondaryContainer = Color(0xFFE1E9DD),
    onSecondaryContainer = Color(0xFF283F37),
    tertiary = Color(0xFF775C37),
    tertiaryContainer = Color(0xFFF4E5CE),
    onTertiaryContainer = Color(0xFF493316),
    background = Color(0xFFFBF8F0),
    onBackground = Color(0xFF202621),
    surface = Color(0xFFFBF8F0),
    surfaceContainerLow = Color(0xFFF5F0E5),
    surfaceContainer = Color(0xFFEFEDE3),
    surfaceContainerHigh = Color(0xFFE8E9DF),
    onSurface = Color(0xFF202621),
    onSurfaceVariant = Color(0xFF4D5A52),
    outline = Color(0xFF728078),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9BD2BD),
    onPrimary = Color(0xFF11392D),
    primaryContainer = Color(0xFF1F5144),
    onPrimaryContainer = Color(0xFFC7EBDD),
    secondary = Color(0xFFB2CCBC),
    secondaryContainer = Color(0xFF30473C),
    onSecondaryContainer = Color(0xFFD7E8DA),
    tertiary = Color(0xFFE0C299),
    tertiaryContainer = Color(0xFF513B21),
    onTertiaryContainer = Color(0xFFF4DAB3),
    background = Color(0xFF151C18),
    onBackground = Color(0xFFE7EBE4),
    surface = Color(0xFF151C18),
    surfaceContainerLow = Color(0xFF1B241F),
    surfaceContainer = Color(0xFF202922),
    surfaceContainerHigh = Color(0xFF273129),
    onSurface = Color(0xFFE7EBE4),
    onSurfaceVariant = Color(0xFFB7C8BC),
    outline = Color(0xFF82968A),
)

@Composable
fun FicShelfTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, typography = Typography, content = content)
}
