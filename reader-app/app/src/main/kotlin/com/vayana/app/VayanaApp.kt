package com.vayana.app

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.eclipsevault.ficshelf.FicShelfApplication
import com.vayana.core.diagnostics.CrashReporter
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltAndroidApp
class VayanaApp : FicShelfApplication() {

    @Inject lateinit var crashReporter: CrashReporter
    @Inject lateinit var ao3LibraryBridge: Ao3LibraryBridge
    internal val requestedBook = MutableStateFlow<Long?>(null)

    override fun openInMainReader(context: Context, storyId: String): Boolean {
        val bookId = ao3LibraryBridge.readerBookId(storyId) ?: return false
        requestedBook.value = bookId
        context.startActivity(Intent(context, MainActivity::class.java))
        return true
    }

    override fun onCreate() {
        super.onCreate()
        crashReporter.install()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { ao3LibraryBridge.follow(library) }
    }
}

class UpdateFileProvider : FileProvider()
