package com.thepsychof.esper.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SelectedFolderDao {
    @Query("SELECT * FROM SelectedFolder ORDER BY displayName COLLATE NOCASE")
    fun observeAll(): Flow<List<SelectedFolder>>

    @Query("SELECT * FROM SelectedFolder WHERE id = :id")
    suspend fun findById(id: Long): SelectedFolder?

    @Query("SELECT * FROM SelectedFolder WHERE treeUri = :treeUri LIMIT 1")
    suspend fun findByTreeUri(treeUri: String): SelectedFolder?

    @Query("SELECT * FROM SelectedFolder ORDER BY displayName COLLATE NOCASE")
    suspend fun getAll(): List<SelectedFolder>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(folder: SelectedFolder): Long

    @Query("UPDATE SelectedFolder SET displayName = :displayName WHERE id = :id")
    suspend fun updateDisplayName(id: Long, displayName: String)

    @Query("UPDATE SelectedFolder SET lastScannedAt = :scannedAt WHERE id = :id")
    suspend fun updateLastScannedAt(id: Long, scannedAt: Long)

    @Query("DELETE FROM SelectedFolder WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface MediaFileDao {
    @Query("SELECT * FROM MediaFile WHERE folderId = :folderId ORDER BY displayName COLLATE NOCASE")
    fun observeForFolder(folderId: Long): Flow<List<MediaFile>>

    @Query("SELECT * FROM MediaFile WHERE id = :id")
    suspend fun findById(id: Long): MediaFile?

    @Query("SELECT * FROM MediaFile WHERE folderId = :folderId")
    suspend fun getForFolder(folderId: Long): List<MediaFile>

    @Query("SELECT id FROM MediaFile WHERE folderId = :folderId AND isAvailable = 0")
    suspend fun getUnavailableIdsForFolder(folderId: Long): List<Long>

    @Query("SELECT * FROM MediaFile WHERE isAvailable = 1")
    suspend fun getAvailable(): List<MediaFile>

    @Upsert
    suspend fun upsertAll(files: List<MediaFile>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(file: MediaFile): Long

    @Query(
        "UPDATE MediaFile SET isAvailable = 0 " +
            "WHERE folderId = :folderId AND lastSeenScanId != :scanId AND isAvailable = 1",
    )
    suspend fun markNotSeenInScan(folderId: Long, scanId: String): Int

    @Query("UPDATE MediaFile SET isAvailable = 0 WHERE id = :id")
    suspend fun markUnavailable(id: Long)

    @Query("UPDATE MediaFile SET isAvailable = 0, lastSeenScanId = 'hidden' WHERE id = :id")
    suspend fun hide(id: Long)

    @Query("SELECT * FROM MediaFile WHERE isAvailable = 1 ORDER BY displayName COLLATE NOCASE")
    fun observeAvailable(): Flow<List<MediaFile>>

    @Query("DELETE FROM MediaFile WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface MovieDao {
    @Query("SELECT * FROM Movie ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<Movie>>

    @Query("SELECT * FROM Movie WHERE mediaFileId = :mediaFileId LIMIT 1")
    suspend fun findByMediaFileId(mediaFileId: Long): Movie?

    @Query("SELECT * FROM Movie WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): Movie?

    @Query("SELECT * FROM Movie")
    suspend fun getAll(): List<Movie>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(movie: Movie): Long

    @Update
    suspend fun update(movie: Movie)

    @Transaction
    suspend fun upsert(movie: Movie): Long {
        val existing = findByMediaFileId(movie.mediaFileId)
        if (existing == null) return insert(movie)
        update(movie.copy(id = existing.id))
        return existing.id
    }

    @Query("DELETE FROM Movie WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface TvShowDao {
    @Query("SELECT * FROM TvShow ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<TvShow>>

    @Query("SELECT * FROM TvShow WHERE normalizedTitle = :normalizedTitle LIMIT 1")
    suspend fun findByNormalizedTitle(normalizedTitle: String): TvShow?

    @Query("SELECT * FROM TvShow WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): TvShow?

    @Query("SELECT * FROM TvShow")
    suspend fun getAll(): List<TvShow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(show: TvShow): Long

    @Update
    suspend fun update(show: TvShow)

    @Transaction
    suspend fun upsert(show: TvShow): Long {
        val existing = findByNormalizedTitle(show.normalizedTitle)
        if (existing == null) return insert(show)
        update(show.copy(id = existing.id))
        return existing.id
    }

    @Query("DELETE FROM TvShow WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface SeasonDao {
    @Query("SELECT * FROM Season ORDER BY tvShowId, seasonNumber")
    fun observeAll(): Flow<List<Season>>

    @Query("SELECT * FROM Season WHERE tvShowId = :tvShowId ORDER BY seasonNumber")
    fun observeForShow(tvShowId: Long): Flow<List<Season>>

    @Query("SELECT * FROM Season WHERE tvShowId = :tvShowId AND seasonNumber = :seasonNumber LIMIT 1")
    suspend fun find(tvShowId: Long, seasonNumber: Int): Season?

    @Query("SELECT * FROM Season WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): Season?

    @Query("SELECT * FROM Season WHERE tvShowId = :tvShowId")
    suspend fun getForShow(tvShowId: Long): List<Season>

    @Query("SELECT * FROM Season")
    suspend fun getAll(): List<Season>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(season: Season): Long

    @Update
    suspend fun update(season: Season)

    @Transaction
    suspend fun upsert(season: Season): Long {
        val existing = find(season.tvShowId, season.seasonNumber)
        if (existing == null) return insert(season)
        update(season.copy(id = existing.id))
        return existing.id
    }

    @Query("DELETE FROM Season WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM Episode ORDER BY tvShowId, seasonId, episodeNumber")
    fun observeAll(): Flow<List<Episode>>

    @Query("SELECT * FROM Episode")
    suspend fun getAll(): List<Episode>

    @Query("SELECT * FROM Episode WHERE tvShowId = :tvShowId ORDER BY seasonId, episodeNumber")
    fun observeForShow(tvShowId: Long): Flow<List<Episode>>

    @Query("SELECT * FROM Episode WHERE mediaFileId = :mediaFileId LIMIT 1")
    suspend fun findByMediaFileId(mediaFileId: Long): Episode?

    @Query(
        """
        SELECT e.* FROM Episode e
        JOIN Season s ON s.id = e.seasonId
        JOIN MediaFile f ON f.id = e.mediaFileId
        WHERE e.tvShowId = (
            SELECT activeEpisode.tvShowId FROM Episode activeEpisode WHERE activeEpisode.mediaFileId = :mediaFileId LIMIT 1
        )
        AND f.isAvailable = 1
        AND (
            s.seasonNumber > (
                SELECT currentSeason.seasonNumber
                FROM Episode activeEpisode JOIN Season currentSeason ON currentSeason.id = activeEpisode.seasonId
                WHERE activeEpisode.mediaFileId = :mediaFileId LIMIT 1
            )
            OR (
                s.seasonNumber = (
                    SELECT currentSeason.seasonNumber
                    FROM Episode activeEpisode JOIN Season currentSeason ON currentSeason.id = activeEpisode.seasonId
                    WHERE activeEpisode.mediaFileId = :mediaFileId LIMIT 1
                )
                AND e.episodeNumber > (
                    SELECT activeEpisode.episodeNumber FROM Episode activeEpisode WHERE activeEpisode.mediaFileId = :mediaFileId LIMIT 1
                )
            )
        )
        ORDER BY s.seasonNumber, e.episodeNumber
        LIMIT 1
        """,
    )
    suspend fun findNextAvailable(mediaFileId: Long): Episode?

    @Query("SELECT * FROM Episode WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): Episode?

    @Query("SELECT * FROM Episode WHERE tvShowId = :tvShowId")
    suspend fun getForShow(tvShowId: Long): List<Episode>

    @Query("SELECT * FROM Episode WHERE seasonId = :seasonId")
    suspend fun getForSeason(seasonId: Long): List<Episode>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(episode: Episode): Long

    @Update
    suspend fun update(episode: Episode)

    @Transaction
    suspend fun upsert(episode: Episode): Long {
        val existing = findByMediaFileId(episode.mediaFileId)
        if (existing == null) return insert(episode)
        update(episode.copy(id = existing.id))
        return existing.id
    }

    @Query("DELETE FROM Episode WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PlaybackSessionDao {
    @Query("SELECT * FROM PlaybackSession WHERE mediaFileId = :mediaFileId ORDER BY updatedAt DESC")
    fun observeForMedia(mediaFileId: Long): Flow<List<PlaybackSession>>

    @Upsert
    suspend fun upsert(session: PlaybackSession): Long

    @Query("DELETE FROM PlaybackSession WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PlaybackStatusDao {
    @Query("SELECT * FROM PlaybackStatus WHERE mediaFileId = :mediaFileId LIMIT 1")
    fun observeForMedia(mediaFileId: Long): Flow<PlaybackStatus?>

    @Query("SELECT * FROM PlaybackStatus WHERE mediaFileId = :mediaFileId LIMIT 1")
    suspend fun findByMediaFileId(mediaFileId: Long): PlaybackStatus?

    @Query("SELECT * FROM PlaybackStatus")
    suspend fun getAll(): List<PlaybackStatus>

    @Query("SELECT * FROM PlaybackStatus ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<PlaybackStatus>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(status: PlaybackStatus): Long

    @Update
    suspend fun update(status: PlaybackStatus)

    @Query("DELETE FROM PlaybackStatus WHERE mediaFileId = :mediaFileId")
    suspend fun deleteForMedia(mediaFileId: Long)

    @Transaction
    suspend fun upsert(status: PlaybackStatus): Long {
        val existing = findByMediaFileId(status.mediaFileId)
        if (existing == null) return insert(status)
        update(status.copy(id = existing.id))
        return existing.id
    }
}

@Dao
interface WatchEventDao {
    @Query("SELECT * FROM WatchEvent ORDER BY watchedAtUtcMs DESC, createdAt DESC")
    fun observeAll(): Flow<List<WatchEvent>>

    @Query("SELECT * FROM WatchEvent ORDER BY watchedAtUtcMs DESC, createdAt DESC")
    suspend fun getAll(): List<WatchEvent>

    @Query("SELECT * FROM WatchEvent WHERE eventId = :eventId LIMIT 1")
    suspend fun find(eventId: String): WatchEvent?

    @Upsert
    suspend fun upsert(event: WatchEvent)

    @Query("UPDATE WatchEvent SET watchedAtUtcMs = :watchedAtUtcMs WHERE eventId = :eventId")
    suspend fun updateTimestamp(eventId: String, watchedAtUtcMs: Long?)

    @Query("DELETE FROM WatchEvent WHERE eventId = :eventId")
    suspend fun delete(eventId: String): Int
}

@Dao
interface SyncRecordDao {
    @Query("SELECT * FROM SyncRecord ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SyncRecord>>

    @Query(
        "SELECT * FROM SyncRecord WHERE entityType = :entityType AND entityId = :entityId " +
            "AND operation = :operation LIMIT 1",
    )
    suspend fun find(entityType: String, entityId: String, operation: String): SyncRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: SyncRecord): Long

    @Query("DELETE FROM SyncRecord WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM SyncRecord WHERE entityType = :entityType AND entityId = :entityId")
    suspend fun deleteForEntity(entityType: String, entityId: String): Int

    @Query("SELECT * FROM SyncRecord WHERE entityType = :entityType AND operation = :operation")
    suspend fun getForOperation(entityType: String, operation: String): List<SyncRecord>

    @Query("SELECT * FROM SyncRecord WHERE entityType = 'watch_event' AND state = 'failed' ORDER BY createdAt DESC")
    fun observeFailedEvents(): Flow<List<SyncRecord>>

    @Query("DELETE FROM SyncRecord WHERE operation LIKE :operationPrefix || '%'")
    suspend fun deleteForProvider(operationPrefix: String): Int
}

@Dao
interface MetadataCacheDao {
    @Query("SELECT * FROM MetadataCache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun get(cacheKey: String): MetadataCache?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entry: MetadataCache): Long

    @Update
    suspend fun update(entry: MetadataCache)

    @Transaction
    suspend fun upsert(entry: MetadataCache): Long {
        val existing = get(entry.cacheKey)
        if (existing == null) return insert(entry)
        update(entry.copy(id = existing.id))
        return existing.id
    }

    @Query("DELETE FROM MetadataCache WHERE cacheKey = :cacheKey")
    suspend fun delete(cacheKey: String)
}

@Dao
interface TmdbArtworkReferenceDao {
    @Query(
        "SELECT * FROM TmdbArtworkReference " +
            "WHERE mediaFileId = :mediaFileId AND imageKey = :imageKey LIMIT 1",
    )
    suspend fun find(mediaFileId: Long, imageKey: String): TmdbArtworkReference?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(reference: TmdbArtworkReference)

    @Query("DELETE FROM TmdbArtworkReference WHERE imageKey = :imageKey")
    suspend fun deleteForImage(imageKey: String)

    @Query("DELETE FROM TmdbArtworkReference WHERE mediaFileId IN (:mediaFileIds)")
    suspend fun deleteForMediaFiles(mediaFileIds: List<Long>)

    @Query("SELECT DISTINCT imageKey FROM TmdbArtworkReference")
    suspend fun getReferencedImageKeys(): List<String>
}

@Dao
interface PreferenceDao {
    @Query("SELECT * FROM Preference WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): Preference?

    @Query("DELETE FROM Preference WHERE `key` = :key")
    suspend fun delete(key: String)

    @Upsert
    suspend fun upsert(preference: Preference)

    @Query("SELECT * FROM Preference ORDER BY `key`")
    fun observeAll(): Flow<List<Preference>>
}

@Dao
interface PendingWatchDao {
    @Query("SELECT * FROM PendingWatch ORDER BY watchedAtUtcMs DESC")
    fun observeAll(): Flow<List<PendingWatch>>

    @Query("SELECT * FROM PendingWatch ORDER BY watchedAtUtcMs DESC")
    suspend fun getAll(): List<PendingWatch>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: PendingWatch)

    @Update
    suspend fun update(item: PendingWatch)

    @Query("DELETE FROM PendingWatch WHERE id = :id")
    suspend fun delete(id: String)
}
