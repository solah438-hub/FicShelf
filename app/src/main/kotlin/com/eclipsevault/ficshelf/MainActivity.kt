package com.eclipsevault.ficshelf

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.eclipsevault.ficshelf.source.WorkReference
import com.eclipsevault.ficshelf.source.workFromSharedText
import com.eclipsevault.ficshelf.ui.shelf.ShelfApp

internal class SharedAo3Link(val reference: WorkReference?)

class MainActivity : ComponentActivity() {
    private var shared by mutableStateOf<SharedAo3Link?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) receiveShare(intent)
        setContent {
            ShelfApp(
                shared = shared,
                shareHandled = { if (shared === it) shared = null },
                ao3ToolsOnly = intent.getBooleanExtra(EXTRA_AO3_TOOLS, false),
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveShare(intent)
    }

    private fun receiveShare(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND || intent.type !in setOf("text/plain", "text/uri-list")) return
        val extra = runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }.getOrNull()
        val clip = runCatching { intent.clipData?.let { if (it.itemCount > 0) it.getItemAt(0) else null } }.getOrNull()
        val reference = listOfNotNull(extra, clip?.text?.toString(), clip?.uri?.toString())
            .firstNotNullOfOrNull(::workFromSharedText)
        shared = SharedAo3Link(reference)
    }

    companion object {
        const val EXTRA_AO3_TOOLS = "com.eclipsevault.ficshelf.AO3_TOOLS"
    }
}
