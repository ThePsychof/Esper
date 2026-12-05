package com.thepsychof.esper.data

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

class ResumableFileDownloaderTest {
    @Test
    fun interruptedDownloadPreservesBytesAndResumesWithRangeRequest() {
        val content = "esper-apk-content".toByteArray()
        val partialFile = File.createTempFile("esper-update", ".part")
        val requestCount = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/apk") { exchange ->
            if (requestCount.incrementAndGet() == 1) {
                exchange.sendResponseHeaders(200, 0)
                exchange.responseBody.use { it.write(content, 0, 5) }
            } else {
                assertEquals("bytes=5-", exchange.requestHeaders.getFirst("Range"))
                exchange.responseHeaders.add("Content-Range", "bytes 5-${content.lastIndex}/${content.size}")
                exchange.sendResponseHeaders(206, (content.size - 5).toLong())
                exchange.responseBody.use { it.write(content, 5, content.size - 5) }
            }
        }
        server.start()
        try {
            val downloader = ResumableFileDownloader()
            val url = "http://127.0.0.1:${server.address.port}/apk"
            val sha256 = content.sha256()

            assertThrows(IOException::class.java) {
                downloader.download(url, partialFile, content.size.toLong(), sha256) {}
            }
            assertEquals(5L, partialFile.length())

            val progress = mutableListOf<Int>()
            val downloaded = downloader.download(url, partialFile, content.size.toLong(), sha256, progress::add)

            assertEquals(content.toList(), downloaded.readBytes().toList())
            assertEquals(2, requestCount.get())
            assertEquals(100, progress.last())
            assertTrue(progress.first() >= 29)
        } finally {
            server.stop(0)
            partialFile.delete()
        }
    }

    @Test
    fun checksumMismatchDiscardsInvalidPartialDownload() {
        val content = "valid-content".toByteArray()
        val partialFile = File.createTempFile("esper-update", ".part")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/apk") { exchange ->
            exchange.sendResponseHeaders(200, content.size.toLong())
            exchange.responseBody.use { it.write(content) }
        }
        server.start()
        try {
            assertThrows(IOException::class.java) {
                ResumableFileDownloader().download(
                    "http://127.0.0.1:${server.address.port}/apk",
                    partialFile,
                    content.size.toLong(),
                    "0".repeat(64),
                ) {}
            }

            assertEquals(0L, partialFile.length())
        } finally {
            server.stop(0)
            partialFile.delete()
        }
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }
}
