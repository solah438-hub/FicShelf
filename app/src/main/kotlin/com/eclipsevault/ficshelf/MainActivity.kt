package com.eclipsevault.ficshelf

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.eclipsevault.ficshelf.ui.settings.SettingsScreen
import com.eclipsevault.ficshelf.ui.theme.FicShelfTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FicShelfTheme { SettingsScreen() }
        }
    }
}
