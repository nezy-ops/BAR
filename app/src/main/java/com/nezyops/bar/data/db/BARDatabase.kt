package com.nezyops.bar.data.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------------------------
// Entities (Stage 1). UI-facing fields for themes/presets exist now so later stages do not need
// a schema rewrite; nothing in Stage 1 pretends to render them.
// ---------------------------------------------------------------------------------------------

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey @ColumnInfo(name = "key") val key: String,
    @ColumnInfo(name = "value") val value: String,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long
)

@Entity(tableName = "theme_configs")
data class ThemeConfigEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: Int = 1,
    @ColumnInfo(name = "mode") val mode: String = "system",
    @ColumnInfo(name = "accent_color") val accentColor: Int? = null,
    @ColumnInfo(name = "island_corner_radius_dp") val islandCornerRadiusDp: Float = 24f,
    @ColumnInfo(name = "config_json") val configJson: String = ""
)

@Entity(tableName = "notification_preferences")
data class NotificationPreferenceEntity(
    @PrimaryKey @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "enabled") val enabled: Boolean = true,
    @ColumnInfo(name = "priority") val priority: Int = 5,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long
)

@Entity(tableName = "app_exclusions")
data class AppExclusionEntity(
    @PrimaryKey @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "reason") val reason: String? = null,
    @ColumnInfo(name = "created_at_ms") val createdAtMs: Long
)

@Entity(tableName = "event_history")
data class EventHistoryEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "source") val source: String,
    @ColumnInfo(name = "timestamp_ms") val timestampMs: Long,
    /** Allow-listed, truncated safe fields only. Never notification bodies or secrets. */
    @ColumnInfo(name = "payload_summary") val payloadSummary: String,
    @ColumnInfo(name = "processing_state") val processingState: String
)

@Entity(tableName = "system_capabilities")
data class SystemCapabilityEntity(
    @PrimaryKey @ColumnInfo(name = "capability_key") val capabilityKey: String,
    /** null = unknown / not checkable from this process (e.g. needs Shizuku shell). */
    @ColumnInfo(name = "supported") val supported: Boolean?,
    @ColumnInfo(name = "available") val available: Boolean,
    @ColumnInfo(name = "detail") val detail: String,
    @ColumnInfo(name = "checked_at_ms") val checkedAtMs: Long
)

@Entity(tableName = "custom_presets")
data class CustomPresetEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "name") val name: String,
    /** Opaque JSON written by Stage 5. Stage 1 stores it without interpreting it. */
    @ColumnInfo(name = "config_json") val configJson: String,
    @ColumnInfo(name = "created_at_ms") val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long
)

// ---------------------------------------------------------------------------------------------
// DAOs
// ---------------------------------------------------------------------------------------------

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE `key` = :key")
    suspend fun get(key: String): AppSettingsEntity?

    @Query("SELECT * FROM app_settings WHERE `key` = :key")
    fun observe(key: String): Flow<AppSettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: AppSettingsEntity)

    @Query("DELETE FROM app_settings WHERE `key` = :key")
    suspend fun delete(key: String)
}

@Dao
interface ThemeConfigDao {
    @Query("SELECT * FROM theme_configs WHERE id = 1")
    suspend fun get(): ThemeConfigEntity?

    @Query("SELECT * FROM theme_configs WHERE id = 1")
    fun observe(): Flow<ThemeConfigEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: ThemeConfigEntity)
}

@Dao
interface NotificationPreferenceDao {
    @Query("SELECT * FROM notification_preferences ORDER BY package_name")
    fun observeAll(): Flow<List<NotificationPreferenceEntity>>

    @Query("SELECT * FROM notification_preferences WHERE package_name = :packageName")
    suspend fun get(packageName: String): NotificationPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: NotificationPreferenceEntity)

    @Query("DELETE FROM notification_preferences WHERE package_name = :packageName")
    suspend fun delete(packageName: String)
}

@Dao
interface AppExclusionDao {
    @Query("SELECT * FROM app_exclusions ORDER BY package_name")
    fun observeAll(): Flow<List<AppExclusionEntity>>

    @Query("SELECT package_name FROM app_exclusions")
    fun observePackageNames(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: AppExclusionEntity)

    @Query("DELETE FROM app_exclusions WHERE package_name = :packageName")
    suspend fun delete(packageName: String)
}

@Dao
interface EventHistoryDao {
    @Query("SELECT * FROM event_history ORDER BY timestamp_ms DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<EventHistoryEntity>>

    @Query("SELECT * FROM event_history ORDER BY timestamp_ms DESC LIMIT :limit")
    suspend fun recent(limit: Int = 100): List<EventHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: EventHistoryEntity): Long

    @Query("DELETE FROM event_history")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM event_history")
    suspend fun count(): Int
}

@Dao
interface SystemCapabilityDao {
    @Query("SELECT * FROM system_capabilities ORDER BY capability_key")
    fun observeAll(): Flow<List<SystemCapabilityEntity>>

    @Query("SELECT * FROM system_capabilities WHERE capability_key = :key")
    suspend fun get(key: String): SystemCapabilityEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAll(entities: List<SystemCapabilityEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: SystemCapabilityEntity)
}

@Dao
interface CustomPresetDao {
    @Query("SELECT * FROM custom_presets ORDER BY updated_at_ms DESC")
    fun observeAll(): Flow<List<CustomPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CustomPresetEntity): Long

    @Query("DELETE FROM custom_presets WHERE id = :id")
    suspend fun delete(id: Long)
}

// ---------------------------------------------------------------------------------------------
// Database
// ---------------------------------------------------------------------------------------------

@Database(
    entities = [
        AppSettingsEntity::class,
        ThemeConfigEntity::class,
        NotificationPreferenceEntity::class,
        AppExclusionEntity::class,
        EventHistoryEntity::class,
        SystemCapabilityEntity::class,
        CustomPresetEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class BARDatabase : RoomDatabase() {

    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun themeConfigDao(): ThemeConfigDao
    abstract fun notificationPreferenceDao(): NotificationPreferenceDao
    abstract fun appExclusionDao(): AppExclusionDao
    abstract fun eventHistoryDao(): EventHistoryDao
    abstract fun systemCapabilityDao(): SystemCapabilityDao
    abstract fun customPresetDao(): CustomPresetDao

    companion object {
        const val DATABASE_NAME = "bar.db"

        /**
         * v1 (internal pre-release, never shipped publicly) -> v2:
         * theme_configs gains an island corner radius used from Stage 3 onward.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE theme_configs ADD COLUMN island_corner_radius_dp REAL NOT NULL DEFAULT 24.0"
                )
            }
        }

        fun create(context: Context): BARDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                BARDatabase::class.java,
                DATABASE_NAME
            )
                // Deliberately no fallbackToDestructiveMigration(): user settings must survive upgrades.
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
