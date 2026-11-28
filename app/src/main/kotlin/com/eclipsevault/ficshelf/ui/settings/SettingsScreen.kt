package com.eclipsevault.ficshelf.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eclipsevault.ficshelf.BuildConfig
import com.eclipsevault.ficshelf.update.RELEASES_URL
import com.eclipsevault.ficshelf.update.UpdateState
import com.eclipsevault.ficshelf.update.UpdatesViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(beforeAbout: @Composable () -> Unit = {}, model: UpdatesViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    fun install() {
        val update = model.state.value as? UpdateState.Ready ?: return
        if (!update.apk.isFile) {
            model.installFailed()
            return
        }
        val launched = runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", update.apk)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }
        if (launched.isFailure) model.installFailed()
    }

    val allowInstall = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) install()
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { insets ->
        Column(
            modifier = Modifier
                .padding(insets)
                .consumeWindowInsets(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            beforeAbout()
            Text("About", style = MaterialTheme.typography.headlineSmall)
            Text("FicShelf ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
            Text("Created by Ahmed Solah", color = MaterialTheme.colorScheme.onSurfaceVariant)

            HorizontalDivider(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))

            Text("App updates", style = MaterialTheme.typography.headlineSmall)
            val busy = state is UpdateState.Checking || state is UpdateState.Downloading
            when (val update = state) {
                UpdateState.Idle -> Unit
                UpdateState.Checking -> {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text("Checking GitHub Releases…")
                }
                UpdateState.Current -> Text("No newer stable release is available.")
                is UpdateState.Failed -> ErrorMessage(update.message)
                is UpdateState.Downloading -> {
                    Text(if (update.percent == 100) "Verifying the update…" else "Downloading FicShelf ${update.release.tag}…")
                    LinearProgressIndicator(progress = { update.percent / 100f }, modifier = Modifier.fillMaxWidth())
                    Text("${update.percent}% downloaded", style = MaterialTheme.typography.labelMedium)
                }
                is UpdateState.Available -> {
                    Text("FicShelf ${update.release.tag} is available.", style = MaterialTheme.typography.titleMedium)
                    if (update.release.notes.isNotBlank()) Text(update.release.notes)
                    if (update.release.asset == null) {
                        ErrorMessage("This release has no verified FicShelf APK.")
                    } else {
                        Button(onClick = model::download) { Text("Download update") }
                    }
                    update.error?.let { ErrorMessage(it) }
                }
                is UpdateState.Ready -> {
                    Text("FicShelf ${update.release.tag} is ready to install.")
                    Button(onClick = {
                        if (context.packageManager.canRequestPackageInstalls()) {
                            install()
                        } else {
                            val launched = runCatching {
                                allowInstall.launch(
                                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                                        .setData(Uri.fromParts("package", context.packageName, null))
                                )
                            }
                            if (launched.isFailure) model.installFailed()
                        }
                    }) { Text("Install update") }
                    update.error?.let { ErrorMessage(it) }
                }
            }

            OutlinedButton(onClick = model::check, enabled = !busy) { Text("Check for updates") }
            TextButton(onClick = { uriHandler.openUri(RELEASES_URL) }) { Text("View GitHub Releases") }
        }
    }
}

@Composable
private fun ErrorMessage(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error)
}
