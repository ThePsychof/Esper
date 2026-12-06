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

fun episodeIdentifier(episodeNumber: Int, additionalEpisodeNumbers: List<Int> = emptyList()): String =
    (listOf(episodeNumber) + additionalEpisodeNumbers.filter { it > 0 && it != episodeNumber })
        .distinct()
        .joinToString(" & ") { "E${it.toString().padStart(2, '0')}" }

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
