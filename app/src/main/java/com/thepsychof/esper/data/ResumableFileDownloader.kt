package com.thepsychof.esper.data

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal class ResumableFileDownloader {
    fun matchesSha256(file: File, expectedSha256: String): Boolean =
        file.isFile && file.sha256().contentEquals(expectedSha256.hexToBytes())

    fun download(
        url: String,
        partialFile: File,
        expectedSize: Long,
        expectedSha256: String,
        onProgress: (Int) -> Unit,
    ): File {
        require(expectedSize > 0)
        require(url.startsWith("https://")) { "Updates must be downloaded over HTTPS." }
        if (partialFile.exists() && partialFile.length() == expectedSize) {
            if (matchesSha256(partialFile, expectedSha256)) {
                onProgress(100)
                return partialFile
            }
            if (!partialFile.delete()) throw IOException("Could not remove the invalid partial download.")
        } else if (partialFile.length() > expectedSize) {
            if (!partialFile.delete()) throw IOException("Could not remove the oversized partial download.")
        }

        val offset = partialFile.length()
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = NETWORK_TIMEOUT_MS
            connection.readTimeout = NETWORK_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "Esper-Android-Updater")
            if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")

            val responseCode = connection.responseCode
            if (responseCode == 416 && offset > 0) {
                if (!partialFile.delete()) {
                    throw IOException("The update server rejected the resume range and the partial file could not be cleared.")
                }
                throw IOException("The update resume range was rejected. Tap to retry the download.")
            }
            if (responseCode !in 200..299) {
                throw IOException("Update download failed (HTTP $responseCode).")
            }
            val append = offset > 0 && responseCode == HttpURLConnection.HTTP_PARTIAL
            if (responseCode == HttpURLConnection.HTTP_PARTIAL) {
                val range = connection.getHeaderField("Content-Range")
                val rangeStart = if (append) offset else 0
                if (!range.matchesContentRange(rangeStart, expectedSize)) {
                    throw IOException("The update server returned an invalid resume range.")
                }
            }

            val existingBytes = if (append) offset else 0L
            val digest = MessageDigest.getInstance("SHA-256")
            if (append) partialFile.updateDigest(digest)
            var downloaded = existingBytes
            var lastPercent = ((downloaded * 100) / expectedSize).toInt()
            onProgress(lastPercent)

            connection.inputStream.use { input ->
                FileOutputStream(partialFile, append).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        downloaded += count
                        if (downloaded > expectedSize) {
                            partialFile.delete()
                            throw IOException("The update download exceeded its expected size.")
                        }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                        val percent = ((downloaded * 100) / expectedSize).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                }
            }

            if (downloaded != expectedSize) {
                throw IOException("The update download was incomplete.")
            }
            if (!MessageDigest.isEqual(expectedSha256.hexToBytes(), digest.digest())) {
                partialFile.delete()
                throw IOException("The update download failed its SHA-256 integrity check.")
            }
            onProgress(100)
            return partialFile
        } finally {
            connection.disconnect()
        }
    }

    private fun File.sha256(): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        updateDigest(digest)
        return digest.digest()
    }

    private fun File.updateDigest(digest: MessageDigest) {
        FileInputStream(this).use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
    }

    private fun String?.matchesContentRange(offset: Long, expectedSize: Long): Boolean {
        val match = CONTENT_RANGE_PATTERN.matchEntire(this.orEmpty()) ?: return false
        return match.groupValues[1].toLongOrNull() == offset &&
            match.groupValues[3].toLongOrNull() == expectedSize
    }

    private fun String.hexToBytes(): ByteArray =
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private companion object {
        const val NETWORK_TIMEOUT_MS = 20_000
        const val BUFFER_SIZE = 32 * 1024
        val CONTENT_RANGE_PATTERN = Regex("""bytes (\d+)-(\d+)/(\d+)""")
    }
}
