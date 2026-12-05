package com.thepsychof.esper.ui

internal fun playerRoute(
    uri: String,
    title: String,
    mediaFileId: Long?,
    encode: (String) -> String,
): String = "player?uri=${encode(uri)}&title=${encode(title)}&mediaFileId=${mediaFileId ?: -1}"
