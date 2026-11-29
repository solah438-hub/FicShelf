package com.eclipsevault.ficshelf

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.eclipsevault.ficshelf.library.LibraryDatabase
import com.eclipsevault.ficshelf.library.LibraryRepository
import com.eclipsevault.ficshelf.library.ShelfPreferences
import com.eclipsevault.ficshelf.source.Ao3AccessPolicy
import com.eclipsevault.ficshelf.source.Ao3Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

open class FicShelfApplication : Application() {
    internal val preferences by lazy { ShelfPreferences(this) }
    internal val source by lazy { Ao3Source(Ao3AccessPolicy(this)) }
    private val database by lazy {
        Room.databaseBuilder(this, LibraryDatabase::class.java, "ficshelf.db").build()
    }
    internal val library by lazy { LibraryRepository(this, database, preferences) }

    open fun openInMainReader(context: Context, storyId: String): Boolean = false

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            runCatching { library.cleanRetiredFiles() }
            runCatching { library.recoverDownloads() }
        }
    }
}
