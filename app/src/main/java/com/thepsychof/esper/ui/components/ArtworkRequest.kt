package com.thepsychof.esper.ui.components

import com.thepsychof.esper.data.Episode
import com.thepsychof.esper.data.Movie
import com.thepsychof.esper.data.TvShow
import com.thepsychof.esper.data.backdropUrl
import com.thepsychof.esper.data.posterUrl
import com.thepsychof.esper.data.stillUrl

enum class TitleCardLayout {
    PORTRAIT,
    LANDSCAPE,
}

data class ArtworkRequest(
    val metadataUrl: String?,
    val title: String,
    val layout: TitleCardLayout,
    val mediaFileId: Long? = null,
    val episodeNumber: Int? = null,
)

object ArtworkRequests {
    fun moviePoster(movie: Movie) =
        ArtworkRequest(movie.posterUrl(), movie.title, TitleCardLayout.PORTRAIT, movie.mediaFileId)

    fun movieBackdrop(movie: Movie) =
        ArtworkRequest(movie.backdropUrl(), movie.title, TitleCardLayout.LANDSCAPE, movie.mediaFileId)

    fun showPoster(show: TvShow, mediaFileId: Long) =
        ArtworkRequest(
            metadataUrl = show.posterUrl(),
            title = show.title,
            layout = TitleCardLayout.PORTRAIT,
            mediaFileId = mediaFileId,
        )

    fun showBackdrop(show: TvShow, mediaFileId: Long) =
        ArtworkRequest(
            metadataUrl = show.backdropUrl(),
            title = show.title,
            layout = TitleCardLayout.LANDSCAPE,
            mediaFileId = mediaFileId,
        )

    fun episode(episode: Episode?, showTitle: String) =
        ArtworkRequest(
            metadataUrl = episode?.stillUrl(),
            title = showTitle,
            layout = TitleCardLayout.LANDSCAPE,
            mediaFileId = episode?.mediaFileId,
            episodeNumber = episode?.episodeNumber,
        )

    fun local(title: String, layout: TitleCardLayout = TitleCardLayout.PORTRAIT) =
        ArtworkRequest(null, title, layout)
}
