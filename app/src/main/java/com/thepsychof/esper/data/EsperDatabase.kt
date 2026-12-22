package com.thepsychof.esper.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaFile::class,
        SelectedFolder::class,
        Movie::class,
        TvShow::class,
        Season::class,
        Episode::class,
        PlaybackSession::class,
        PlaybackStatus::class,
        WatchEvent::class,
        SyncRecord::class,
        MetadataCache::class,
        TmdbArtworkReference::class,
        Preference::class,
        PendingWatch::class,
    ],
    version = 11,
    exportSchema = true,
)
abstract class EsperDatabase : RoomDatabase() {
    abstract fun selectedFolderDao(): SelectedFolderDao
    abstract fun mediaFileDao(): MediaFileDao
    abstract fun movieDao(): MovieDao
    abstract fun tvShowDao(): TvShowDao
    abstract fun seasonDao(): SeasonDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun playbackSessionDao(): PlaybackSessionDao
    abstract fun playbackStatusDao(): PlaybackStatusDao
    abstract fun watchEventDao(): WatchEventDao
    abstract fun syncRecordDao(): SyncRecordDao
    abstract fun metadataCacheDao(): MetadataCacheDao
    abstract fun tmdbArtworkReferenceDao(): TmdbArtworkReferenceDao
    abstract fun preferenceDao(): PreferenceDao
    abstract fun pendingWatchDao(): PendingWatchDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE MediaFile ADD COLUMN addedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE MediaFile SET addedAt = lastModified WHERE addedAt = 0")
                db.execSQL("ALTER TABLE Movie ADD COLUMN tmdbId INTEGER")
                db.execSQL("ALTER TABLE Movie ADD COLUMN overview TEXT")
                db.execSQL("ALTER TABLE Movie ADD COLUMN posterPath TEXT")
                db.execSQL("ALTER TABLE Movie ADD COLUMN backdropPath TEXT")
                db.execSQL("ALTER TABLE Movie ADD COLUMN releaseDate TEXT")
                db.execSQL("ALTER TABLE Movie ADD COLUMN metadataUpdatedAt INTEGER")
                db.execSQL("ALTER TABLE TvShow ADD COLUMN tmdbId INTEGER")
                db.execSQL("ALTER TABLE TvShow ADD COLUMN overview TEXT")
                db.execSQL("ALTER TABLE TvShow ADD COLUMN posterPath TEXT")
                db.execSQL("ALTER TABLE TvShow ADD COLUMN backdropPath TEXT")
                db.execSQL("ALTER TABLE TvShow ADD COLUMN firstAirDate TEXT")
                db.execSQL("ALTER TABLE TvShow ADD COLUMN metadataUpdatedAt INTEGER")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "`index_SyncRecord_entityType_entityId_operation` " +
                        "ON `SyncRecord` (`entityType`, `entityId`, `operation`)",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE MediaFile ADD COLUMN thumbnailPath TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE MediaFile ADD COLUMN thumbnailFingerprint TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE Episode ADD COLUMN stillPath TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `TmdbArtworkReference` (
                        `mediaFileId` INTEGER NOT NULL,
                        `imageKey` TEXT NOT NULL,
                        PRIMARY KEY(`mediaFileId`, `imageKey`),
                        FOREIGN KEY(`mediaFileId`) REFERENCES `MediaFile`(`id`)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_TmdbArtworkReference_imageKey` " +
                        "ON `TmdbArtworkReference` (`imageKey`)",
                )
                db.execSQL("DELETE FROM Preference WHERE `key` = 'secret.tmdb.api_key'")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE `PlaybackStatus_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `mediaFileId` INTEGER NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `isWatched` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `PlaybackStatus_new`
                        (`id`, `mediaFileId`, `positionMs`, `durationMs`, `isWatched`, `updatedAt`)
                    SELECT `id`, `mediaFileId`, `positionMs`, `durationMs`, `isWatched`, `updatedAt`
                    FROM `PlaybackStatus`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `PlaybackStatus`")
                db.execSQL("ALTER TABLE `PlaybackStatus_new` RENAME TO `PlaybackStatus`")
                db.execSQL(
                    "CREATE UNIQUE INDEX `index_PlaybackStatus_mediaFileId` " +
                        "ON `PlaybackStatus` (`mediaFileId`)",
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Movie ADD COLUMN imdbId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE Movie ADD COLUMN traktId INTEGER DEFAULT NULL")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `WatchEvent` (
                        `eventId` TEXT NOT NULL,
                        `mediaFileId` INTEGER NOT NULL,
                        `watchedAtUtcMs` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        `source` TEXT NOT NULL,
                        PRIMARY KEY(`eventId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_WatchEvent_mediaFileId` " +
                        "ON `WatchEvent` (`mediaFileId`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_WatchEvent_watchedAtUtcMs` " +
                        "ON `WatchEvent` (`watchedAtUtcMs`)",
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `WatchEvent`
                        (`eventId`, `mediaFileId`, `watchedAtUtcMs`, `createdAt`, `source`)
                    SELECT
                        'legacy-playback:' || `mediaFileId`,
                        `mediaFileId`,
                        CASE WHEN `updatedAt` > 0 THEN `updatedAt` ELSE NULL END,
                        CASE WHEN `updatedAt` > 0 THEN `updatedAt` ELSE 0 END,
                        'migration'
                    FROM `PlaybackStatus`
                    WHERE `isWatched` = 1
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `SyncRecord`
                        (`entityType`, `entityId`, `operation`, `state`, `createdAt`, `completedAt`)
                    SELECT
                        'watch_event',
                        'legacy-playback:' || `entityId`,
                        `operation`,
                        `state`,
                        `createdAt`,
                        `completedAt`
                    FROM `SyncRecord`
                    WHERE `entityType` = 'movie'
                        AND `operation` LIKE 'trakt-history:%'
                        AND EXISTS (
                            SELECT 1 FROM `WatchEvent`
                            WHERE `eventId` = 'legacy-playback:' || `SyncRecord`.`entityId`
                        )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Episode ADD COLUMN additionalEpisodeNumbers TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE WatchEvent ADD COLUMN episodeNumber INTEGER DEFAULT NULL")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE MediaFile ADD COLUMN identificationLocked INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `PendingWatch` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `isMovie` INTEGER NOT NULL,
                        `year` INTEGER,
                        `seasonNumber` INTEGER,
                        `episodeNumber` INTEGER,
                        `watchedAtUtcMs` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `source` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE SyncRecord ADD COLUMN lastError TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE SyncRecord ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE SyncRecord ADD COLUMN nextRetryAt INTEGER DEFAULT NULL")
            }
        }

        @Volatile
        private var instance: EsperDatabase? = null

        fun getInstance(context: Context): EsperDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    EsperDatabase::class.java,
                    "esper-local.db",
                ).addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                )
                    .build().also { instance = it }
            }
    }
}
