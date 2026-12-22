package com.example.data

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

@Entity(tableName = "device_profiles")
data class DeviceProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val peripheralType: String,
    val profileName: String,
    val isActive: Boolean = false,
    val settingsJson: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "macros")
data class MacroItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val peripheralType: String,
    val label: String,
    val combo: String,
    val delayMs: Int = 25,
)

@Entity(tableName = "button_remaps")
data class ButtonRemapEntity(
    @PrimaryKey val remapKey: String,
    val peripheralType: String,
    val sourceButton: String,
    val targetButton: String,
    val turboEnabled: Boolean = false,
)

@Entity(tableName = "connection_logs")
data class ConnectionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val peripheralType: String,
    val transportMode: String,
    val eventMessage: String,
    val packetCount: Long = 0,
)

@Dao
interface DeviceProfileDao {
    @Query("SELECT * FROM device_profiles ORDER BY peripheralType, isActive DESC, updatedAt DESC")
    fun observeAll(): Flow<List<DeviceProfileEntity>>

    @Query("SELECT * FROM device_profiles WHERE peripheralType = :type ORDER BY isActive DESC, updatedAt DESC")
    suspend fun getForType(type: String): List<DeviceProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DeviceProfileEntity): Long

    @Query("UPDATE device_profiles SET isActive = CASE WHEN id = :activeId THEN 1 ELSE 0 END WHERE peripheralType = :type")
    suspend fun setActive(type: String, activeId: Int)

    @Query("DELETE FROM device_profiles WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("SELECT COUNT(*) FROM device_profiles")
    suspend fun count(): Int
}

@Dao
interface MacroDao {
    @Query("SELECT * FROM macros ORDER BY peripheralType, id ASC")
    fun observeAll(): Flow<List<MacroItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: MacroItemEntity)

    @Query("DELETE FROM macros WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("SELECT COUNT(*) FROM macros")
    suspend fun count(): Int
}

@Dao
interface ButtonRemapDao {
    @Query("SELECT * FROM button_remaps ORDER BY peripheralType, sourceButton ASC")
    fun observeAll(): Flow<List<ButtonRemapEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ButtonRemapEntity)

    @Query("DELETE FROM button_remaps WHERE remapKey = :key")
    suspend fun delete(key: String)
}

@Dao
interface ConnectionLogDao {
    @Query("SELECT * FROM connection_logs ORDER BY timestamp DESC LIMIT 120")
    fun observeRecent(): Flow<List<ConnectionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ConnectionLogEntity)

    @Query("DELETE FROM connection_logs")
    suspend fun clearAll()
}

@Database(
    entities = [
        DeviceProfileEntity::class,
        MacroItemEntity::class,
        ButtonRemapEntity::class,
        ConnectionLogEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class UsbHubDatabase : RoomDatabase() {
    abstract fun profileDao(): DeviceProfileDao
    abstract fun macroDao(): MacroDao
    abstract fun remapDao(): ButtonRemapDao
    abstract fun logDao(): ConnectionLogDao

    companion object {
        @Volatile
        private var INSTANCE: UsbHubDatabase? = null

        fun getInstance(context: Context): UsbHubDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    UsbHubDatabase::class.java,
                    "usb_hub_control.db",
                ).fallbackToDestructiveMigration(true).build().also { INSTANCE = it }
            }
    }
}
