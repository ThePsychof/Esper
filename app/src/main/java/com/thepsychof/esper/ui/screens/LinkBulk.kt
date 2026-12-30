package com.thepsychof.esper.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thepsychof.esper.data.EsperDatabase
import com.thepsychof.esper.data.FilenameParser
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.MediaKind
import com.thepsychof.esper.data.STREAM_LINKS_FOLDER_URI
import com.thepsychof.esper.data.StreamLinks
import com.thepsychof.esper.ui.theme.EsperColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal enum class LinkAction(val label: String) { UPDATE("update"), NEW("new"), SAVED("saved") }

internal class PlannedLink(
    val link: String,
    val name: String,
    val action: LinkAction,
    val fileId: Long? = null,
)

internal class LinkPlan(val items: List<PlannedLink>) {
    val updates = items.filter { it.action == LinkAction.UPDATE }
    val fresh = items.filter { it.action == LinkAction.NEW }.map { it.link }
}

private fun plain(title: String) = title.lowercase().filter(Char::isLetterOrDigit)

private fun episodeKey(title: String, season: Int, episode: Int) = "e|${plain(title)}|$season|$episode"

private fun movieKey(title: String, year: Int?) = "m|${plain(title)}|$year"

private fun nameKey(name: String): String? {
    val parsed = FilenameParser.parse(name)
    val title = parsed.title ?: return null
    return when (parsed.kind) {
        MediaKind.TV_EPISODE -> {
            val season = parsed.season ?: return null
            val episode = parsed.episode ?: return null
            episodeKey(title, season, episode)
        }
        MediaKind.MOVIE -> movieKey(title, parsed.year)
        MediaKind.UNKNOWN -> null
    }
}

/** Matches pasted links to saved ones, across any number of shows, seasons and movies. */
private suspend fun planLinks(context: Context, links: List<String>): LinkPlan = withContext(Dispatchers.IO) {
    val database = EsperDatabase.getInstance(context)
    val folder = database.selectedFolderDao().findByTreeUri(STREAM_LINKS_FOLDER_URI)
    val saved = folder?.let { database.mediaFileDao().getForFolder(it.id) }
        .orEmpty()
        .filter { it.isAvailable }
    val savedLinks = saved.mapTo(hashSetOf()) { it.contentUri }

    // A few at a time, so a long list of random-looking links doesn't flood the server.
    val limit = Semaphore(4)
    val names = coroutineScope {
        links.map { link ->
            async {
                val name = StreamLinks.name(link)
                link to if (link !in savedLinks && nameKey(name) == null) {
                    limit.withPermit { StreamLinks.serverName(link) } ?: name
                } else {
                    name
                }
            }
        }.awaitAll()
    }

    // What each saved title is known as: its filename, and what it was identified as.
    val shows = database.tvShowDao().getAll().associateBy { it.id }
    val seasons = database.seasonDao().getAll().associateBy { it.id }
    val episodes = database.episodeDao().getAll().associateBy { it.mediaFileId }
    val movies = database.movieDao().getAll().associateBy { it.mediaFileId }
    fun keys(file: MediaFile): Set<String> {
        val result = hashSetOf<String>()
        nameKey(file.displayName)?.let(result::add)
        episodes[file.id]?.let { episode ->
            val show = shows[episode.tvShowId]
            val season = episode.seasonId?.let(seasons::get)
            if (show != null && season != null) {
                result += episodeKey(show.title, season.seasonNumber, episode.episodeNumber)
            }
        }
        movies[file.id]?.let { result += movieKey(it.title, it.year) }
        return result
    }

    // Titles whose link is in the pasted list are already up to date.
    val free = saved.filterNot { it.contentUri in links }.toMutableList()
    val matches = HashMap<String, Long>()
    fun match(link: String, find: () -> MediaFile?) {
        if (link in savedLinks || link in matches) return
        val file = find() ?: return
        free.remove(file)
        matches[link] = file.id
    }
    // Identical filenames first, so two qualities of one episode don't swap links.
    names.forEach { (link, name) ->
        if (nameKey(name) != null) {
            match(link) { free.firstOrNull { it.displayName.equals(name, ignoreCase = true) } }
        }
    }
    names.forEach { (link, name) ->
        val key = nameKey(name) ?: return@forEach
        match(link) { free.firstOrNull { key in keys(it) } }
    }

    LinkPlan(
        names.map { (link, name) ->
            val fileId = matches[link]
            val action = when {
                link in savedLinks -> LinkAction.SAVED
                fileId != null -> LinkAction.UPDATE
                else -> LinkAction.NEW
            }
            PlannedLink(link, name, action, fileId)
        },
    )
}

/** Null while the pasted links are being checked. */
@Composable
internal fun rememberLinkPlan(links: List<String>): LinkPlan? {
    val context = LocalContext.current.applicationContext
    val plan by produceState<LinkPlan?>(null, links) {
        value = null
        if (links.isEmpty()) return@produceState
        // Wait for typing to stop before asking any server.
        delay(500)
        value = planLinks(context, links)
    }
    return plan
}

@Composable
internal fun LinkPlanPreview(plan: LinkPlan?) {
    if (plan == null || (plan.items.size < 2 && plan.updates.isEmpty())) return
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 140.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        plan.items.forEach { item ->
            Text(
                listOfNotNull(item.action.label, item.name, StreamLinks.expiryLabel(item.link))
                    .joinToString(" · "),
                modifier = Modifier.padding(top = 6.dp),
                color = if (item.action == LinkAction.UPDATE) EsperColors.Cyan else EsperColors.Text,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Returns how many titles got their new link. */
internal suspend fun applyLinkUpdates(context: Context, updates: List<PlannedLink>): Int =
    updates.count { item ->
        val fileId = item.fileId
        fileId != null && StreamLinks.update(context, fileId, item.link)
    }