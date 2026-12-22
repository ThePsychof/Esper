package com.thepsychof.esper.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    foreignKeys = [ForeignKey(
        entity = SelectedFolder::class,
        parentColumns = ["id"],
        childColumns = ["folderId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("folderId"), Index(value = ["contentUri"], unique = true)],
)
data class MediaFile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long,
    val contentUri: String,
    val displayName: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val lastModified: Long,
    val lastSeenScanId: String,
    val isAvailable: Boolean = true,
    @ColumnInfo(defaultValue = "0") val addedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "NULL") val thumbnailPath: String? = null,
    @ColumnInfo(defaultValue = "NULL") val thumbnailFingerprint: String? = null,
    @ColumnInfo(defaultValue = "0") val identificationLocked: Boolean = false,
)

@Entity(indices = [Index(value = ["treeUri"], unique = true)])
data class SelectedFolder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treeUri: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long? = null,
)

@Entity(
    foreignKeys = [ForeignKey(
        entity = MediaFile::class,
        parentColumns = ["id"],
        childColumns = ["mediaFileId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["mediaFileId"], unique = true)],
)
data class Movie(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaFileId: Long,
    val title: String,
    val year: Int? = null,
    val parseConfidence: Float = 0f,
    val tmdbId: Int? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseDate: String? = null,
    val metadataUpdatedAt: Long? = null,
    @ColumnInfo(defaultValue = "NULL") val imdbId: String? = null,
    @ColumnInfo(defaultValue = "NULL") val traktId: Int? = null,
)

@Entity(indices = [Index(value = ["normalizedTitle"], unique = true)])
data class TvShow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val normalizedTitle: String,
    val tmdbId: Int? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val firstAirDate: String? = null,
    val metadataUpdatedAt: Long? = null,
)

@Entity(
    foreignKeys = [ForeignKey(
        entity = TvShow::class,
        parentColumns = ["id"],
        childColumns = ["tvShowId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["tvShowId", "seasonNumber"], unique = true)],
)
data class Season(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tvShowId: Long,
    val seasonNumber: Int,
)

@Entity(
    foreignKeys = [
        ForeignKey(
            entity = TvShow::class,
            parentColumns = ["id"],
            childColumns = ["tvShowId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = Season::class,
            parentColumns = ["id"],
            childColumns = ["seasonId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = MediaFile::class,
            parentColumns = ["id"],
            childColumns = ["mediaFileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tvShowId"), Index("seasonId"), Index(value = ["mediaFileId"], unique = true)],
)
data class Episode(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tvShowId: Long,
    val seasonId: Long? = null,
    val mediaFileId: Long,
    val episodeNumber: Int,
    val title: String? = null,
    val parseConfidence: Float = 0f,
    @ColumnInfo(defaultValue = "NULL") val stillPath: String? = null,
    @ColumnInfo(defaultValue = "NULL") val additionalEpisodeNumbers: String? = null,
)

@Entity(
    foreignKeys = [ForeignKey(
        entity = MediaFile::class,
        parentColumns = ["id"],
        childColumns = ["mediaFileId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("mediaFileId")],
)
data class PlaybackSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaFileId: Long,
    val positionMs: Long,
    val durationMs: Long,
    val startedAt: Long,
    val updatedAt: Long,
)

@Entity(indices = [Index(value = ["mediaFileId"], unique = true)])
data class PlaybackStatus(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaFileId: Long,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val isWatched: Boolean = false,
    val updatedAt: Long,
)

// Keep event history if a file is removed from the local library.
@Entity(indices = [Index("mediaFileId"), Index("watchedAtUtcMs")])
data class WatchEvent(
    @PrimaryKey val eventId: String,
    val mediaFileId: Long,
    val watchedAtUtcMs: Long?,
    val createdAt: Long,
    val source: String,
    @ColumnInfo(defaultValue = "NULL") val episodeNumber: Int? = null,
)

@Entity(
    indices = [
        Index("entityType"),
        Index("entityId"),
        Index(value = ["entityType", "entityId", "operation"], unique = true),
    ],
)
data class SyncRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val state: String,
    val createdAt: Long,
    val completedAt: Long? = null,
    @ColumnInfo(defaultValue = "NULL") val lastError: String? = null,
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
    @ColumnInfo(defaultValue = "NULL") val nextRetryAt: Long? = null,
)

@Entity(indices = [Index(value = ["cacheKey"], unique = true)])
data class MetadataCache(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cacheKey: String,
    val value: String,
    val updatedAt: Long,
)

@Entity(
    primaryKeys = ["mediaFileId", "imageKey"],
    foreignKeys = [ForeignKey(
        entity = MediaFile::class,
        parentColumns = ["id"],
        childColumns = ["mediaFileId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("imageKey")],
)
data class TmdbArtworkReference(
    val mediaFileId: Long,
    val imageKey: String,
)

@Entity
data class Preference(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long,
)

/** A network-stream or party watch that could not be identified yet. */
@Entity
data class PendingWatch(
    @PrimaryKey val id: String,
    val title: String,
    val isMovie: Boolean,
    val year: Int? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val watchedAtUtcMs: Long,
    val createdAt: Long,
    val source: String,
)
