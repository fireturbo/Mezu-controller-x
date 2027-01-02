package com.example.downloads

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "download_history")
data class DownloadRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val formatLabel: String,
    val isAudioOnly: Boolean,
    val extension: String,
    val savedUriString: String,
    val savedDisplayPath: String,
    val fileSizeBytes: Long,
    val durationSec: Long,
    val downloadedAt: Long = System.currentTimeMillis(),
)

@Dao
interface DownloadRecordDao {
    @Query("SELECT * FROM download_history ORDER BY downloadedAt DESC")
    fun observeAll(): Flow<List<DownloadRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: DownloadRecordEntity): Long

    @Query("DELETE FROM download_history WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM download_history")
    suspend fun clearAll()
}

/**
 * Dedicated Room database for video/audio download history so the existing
 * UsbHubDatabase schema and saved user profiles remain untouched.
 */
@Database(
    entities = [DownloadRecordEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class DownloadsDatabase : RoomDatabase() {
    abstract fun downloadRecordDao(): DownloadRecordDao

    companion object {
        @Volatile
        private var INSTANCE: DownloadsDatabase? = null

        fun getInstance(context: Context): DownloadsDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DownloadsDatabase::class.java,
                    "downloads_history.db",
                ).fallbackToDestructiveMigration(true).build().also { INSTANCE = it }
            }
    }
}
