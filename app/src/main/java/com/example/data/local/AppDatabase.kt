package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.migration.Migration
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [SoundSchedule::class, SoundGroup::class, CustomSound::class],
    version = 15,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun soundDao(): SoundDao

    companion object {
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `bellSequenceConfigJson` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `bellStartNodeId` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `reservationType` TEXT DEFAULT 'NONE'")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `oneTimeDate` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `cardDisplayMode` TEXT NOT NULL DEFAULT 'PROGRESS_RING'")
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `targetDate` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `dDayTitle` TEXT DEFAULT NULL")
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `categoryIcon` TEXT NOT NULL DEFAULT 'BELL'")
                
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `cardDisplayMode` TEXT NOT NULL DEFAULT 'COUNTDOWN'")
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `badgeText` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add indices to sound_schedules
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_groupId` ON `sound_schedules` (`groupId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_isEnabled` ON `sound_schedules` (`isEnabled`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_groupId_isEnabled` ON `sound_schedules` (`groupId`, `isEnabled`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_hour_minute` ON `sound_schedules` (`hour`, `minute`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_schedules_sortOrder` ON `sound_schedules` (`sortOrder`)")

                // Add indices to sound_groups
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_isEnabled` ON `sound_groups` (`isEnabled`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_name` ON `sound_groups` (`name`)")

                // Add indices to custom_sounds
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_isBuiltIn` ON `custom_sounds` (`isBuiltIn`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_name` ON `custom_sounds` (`name`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_sounds_uriPath` ON `custom_sounds` (`uriPath`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `category` TEXT NOT NULL DEFAULT 'SOUND'")
                database.execSQL("ALTER TABLE `custom_sounds` ADD COLUMN `category` TEXT NOT NULL DEFAULT 'SOUND'")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_schedules` ADD COLUMN `soundTracks` TEXT NOT NULL DEFAULT '[]'")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `sound_groups` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_sound_groups_sortOrder` ON `sound_groups` (`sortOrder`)")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "media_sound_alarm_db"
                )
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_6_7, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15)
                .fallbackToDestructiveMigration()
                .addCallback(DatabaseCallback(context))
                .build()
                INSTANCE = instance
                instance
            }
        }

        private class DatabaseCallback(
            private val context: Context
        ) : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                INSTANCE?.let { database ->
                    CoroutineScope(Dispatchers.IO).launch {
                        populateDatabase(database.soundDao())
                    }
                }
            }

            suspend fun populateDatabase(dao: SoundDao) {
                // Initial installation: NO groups and NO alarms pre-populated per user request.
                // Pre-populate Built-in Sounds only so sound library is ready.
                val builtInBase = listOf(
                    CustomSound(name = "디지털 챠임 (Chime)", uriPath = "builtin_chime", isBuiltIn = true, durationSeconds = 5),
                    CustomSound(name = "클래식 벨 (Bell)", uriPath = "builtin_bell", isBuiltIn = true, durationSeconds = 8),
                    CustomSound(name = "부드러운 피아노 (Piano)", uriPath = "builtin_piano", isBuiltIn = true, durationSeconds = 10),
                    CustomSound(name = "새소리 (Nature Birds)", uriPath = "builtin_birds", isBuiltIn = true, durationSeconds = 12),
                    CustomSound(name = "어쿠스틱 기타 (Guitar)", uriPath = "builtin_guitar", isBuiltIn = true, durationSeconds = 8)
                )
                dao.insertCustomSounds(builtInBase)
            }
        }
    }
}
