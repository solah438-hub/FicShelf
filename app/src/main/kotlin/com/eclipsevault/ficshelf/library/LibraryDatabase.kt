package com.eclipsevault.ficshelf.library

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "stories", indices = [Index(value = ["sourceUrl"], unique = true)])
internal data class StoryRecord(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val metadata: String,
    val chapters: String,
    val fileName: String,
    val fileBytes: Long,
    val addedAt: Long,
    val downloadedAt: Long,
    val favorite: Boolean = false,
    val adultConsent: Boolean = false,
) {
    fun details() = WorkMetadata.fromJson(metadata)
    fun chapterList() = decodeChapters(chapters)
}

@Entity(tableName = "reading", foreignKeys = [ForeignKey(
    entity = StoryRecord::class, parentColumns = ["id"], childColumns = ["storyId"], onDelete = ForeignKey.CASCADE
)])
internal data class ReadingRecord(
    @PrimaryKey val storyId: String,
    val locator: String,
    val chapter: String,
    val progress: Double,
    val lastOpened: Long,
    val seconds: Long,
    val completed: Boolean,
)

@Entity(tableName = "bookmarks", foreignKeys = [ForeignKey(
    entity = StoryRecord::class, parentColumns = ["id"], childColumns = ["storyId"], onDelete = ForeignKey.CASCADE
)], indices = [Index("storyId")])
internal data class BookmarkRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val storyId: String,
    val title: String,
    val locator: String,
    val createdAt: Long,
)

@Entity(tableName = "collections", indices = [Index(value = ["name"], unique = true)])
internal data class CollectionRecord(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(
    tableName = "memberships", primaryKeys = ["storyId", "collectionId"],
    foreignKeys = [
        ForeignKey(entity = StoryRecord::class, parentColumns = ["id"], childColumns = ["storyId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = CollectionRecord::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE)
    ], indices = [Index("collectionId")]
)
internal data class MembershipRecord(val storyId: String, val collectionId: Long)

internal object DownloadStatus {
    const val Queued = "Queued"
    const val Downloading = "Downloading"
    const val Preparing = "Preparing book"
    const val Complete = "Completed"
    const val Failed = "Failed"
    const val Cancelled = "Cancelled"
    val active = setOf(Queued, Downloading, Preparing)
}

@Entity(tableName = "downloads", indices = [Index("storyId")])
internal data class DownloadRecord(
    @PrimaryKey val id: String,
    val storyId: String,
    val sourceUrl: String,
    val title: String,
    val metadata: String,
    val assetUrl: String,
    val adultConsent: Boolean,
    val update: Boolean,
    val queuedAt: Long,
    val chapterKeys: String = "[]",
    val status: String = DownloadStatus.Queued,
    val bytes: Long = 0,
    val total: Long = 0,
    val error: String? = null,
)

@Dao
internal interface LibraryDao {
    @Query("SELECT * FROM stories") fun stories(): Flow<List<StoryRecord>>
    @Query("SELECT * FROM stories WHERE id = :id") suspend fun story(id: String): StoryRecord?
    @Query("SELECT * FROM stories WHERE id = :id") fun observeStory(id: String): Flow<StoryRecord?>
    @Query("SELECT fileName FROM stories") suspend fun publicationNames(): List<String>
    @Upsert suspend fun saveStory(story: StoryRecord)
    @Query("UPDATE stories SET favorite = NOT favorite WHERE id = :id") suspend fun toggleFavorite(id: String)
    @Query("DELETE FROM stories WHERE id = :id") suspend fun deleteStory(id: String)

    @Query("SELECT * FROM reading") fun reading(): Flow<List<ReadingRecord>>
    @Query("SELECT * FROM reading WHERE storyId = :id") suspend fun position(id: String): ReadingRecord?
    @Upsert suspend fun savePosition(reading: ReadingRecord)
    @Query("UPDATE reading SET seconds = seconds + :seconds WHERE storyId = :id")
    suspend fun addReadingTime(id: String, seconds: Long)

    @Query("SELECT * FROM bookmarks WHERE storyId = :id ORDER BY createdAt DESC")
    fun bookmarks(id: String): Flow<List<BookmarkRecord>>
    @Insert suspend fun addBookmark(bookmark: BookmarkRecord)
    @Query("DELETE FROM bookmarks WHERE id = :id") suspend fun removeBookmark(id: Long)

    @Query("SELECT * FROM collections ORDER BY name COLLATE NOCASE")
    fun collections(): Flow<List<CollectionRecord>>
    @Insert suspend fun addCollection(collection: CollectionRecord): Long
    @Query("UPDATE collections SET name = :name WHERE id = :id") suspend fun renameCollection(id: Long, name: String)
    @Query("DELETE FROM collections WHERE id = :id") suspend fun removeCollection(id: Long)

    @Query("SELECT * FROM memberships") fun memberships(): Flow<List<MembershipRecord>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addMembership(membership: MembershipRecord)
    @Query("DELETE FROM memberships WHERE storyId = :storyId AND collectionId = :collectionId")
    suspend fun removeMembership(storyId: String, collectionId: Long)

    @Query("SELECT * FROM downloads ORDER BY queuedAt DESC")
    fun downloads(): Flow<List<DownloadRecord>>
    @Query("SELECT * FROM downloads WHERE id = :id") suspend fun download(id: String): DownloadRecord?
    @Query("SELECT * FROM downloads WHERE status NOT IN ('Completed', 'Failed', 'Cancelled') ORDER BY queuedAt")
    suspend fun activeDownloads(): List<DownloadRecord>
    @Insert suspend fun addDownload(download: DownloadRecord)
    @Query("""
        UPDATE downloads SET status = :status, bytes = :bytes, total = :total, error = :error
        WHERE id = :id AND status NOT IN ('Completed', 'Failed', 'Cancelled')
    """)
    suspend fun advanceDownload(id: String, status: String, bytes: Long = 0, total: Long = 0, error: String? = null): Int
}

@Database(
    entities = [StoryRecord::class, ReadingRecord::class, BookmarkRecord::class,
        CollectionRecord::class, MembershipRecord::class, DownloadRecord::class],
    version = 1,
    exportSchema = false,
)
internal abstract class LibraryDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
}
