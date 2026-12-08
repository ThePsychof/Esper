package com.thepsychof.esper.data

import kotlin.math.roundToLong

fun Episode.episodeNumbers(): List<Int> =
    buildList {
        add(episodeNumber)
        additionalEpisodeNumbers.orEmpty()
            .split(',')
            .mapNotNull(String::toIntOrNull)
            .filter { it > 0 && it !in this }
            .forEach(::add)
    }

fun episodeIdentifier(episodeNumber: Int, additionalEpisodeNumbers: List<Int> = emptyList()): String {
    val additional = additionalEpisodeNumbers.filter { it > 0 && it != episodeNumber }.distinct()
    if (additional.isEmpty()) return "E${episodeNumber.toString().padStart(2, '0')}"
    return "E$episodeNumber" + additional.joinToString("") { "&$it" }
}

fun seasonEpisodeIdentifier(
    seasonNumber: Int?,
    episodeNumber: Int,
    additionalEpisodeNumbers: List<Int> = emptyList(),
): String {
    val additional = additionalEpisodeNumbers.filter { it > 0 && it != episodeNumber }.distinct()
    if (additional.isEmpty()) {
        return "S${(seasonNumber ?: 0).toString().padStart(2, '0')}${episodeIdentifier(episodeNumber)}"
    }
    return "S${seasonNumber ?: 0}E$episodeNumber" + additional.joinToString("") { "E$it" }
}

object CombinedEpisodeRules {
    fun estimatedBoundaryPositions(durationMs: Long, episodeCount: Int): List<Long> {
        if (durationMs <= 0 || episodeCount <= 1) return emptyList()
        return (1 until episodeCount).map { boundary ->
            (durationMs.toDouble() * boundary / episodeCount).roundToLong()
                .coerceIn(1, durationMs)
        }
    }

    fun episodeNumbersReached(
        positionMs: Long,
        durationMs: Long,
        episodeNumbers: List<Int>,
    ): List<Int> {
        if (episodeNumbers.size <= 1) return emptyList()
        val crossedBoundaries = estimatedBoundaryPositions(durationMs, episodeNumbers.size)
            .count { positionMs >= it }
        return episodeNumbers.take(crossedBoundaries.coerceAtMost(episodeNumbers.lastIndex))
    }

    fun finalEpisode(episodeNumbers: List<Int>): Int? =
        episodeNumbers.lastOrNull().takeIf { episodeNumbers.size > 1 }
}
