package com.buddy.budget.portfolio.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import kotlin.concurrent.thread

class GoogleDriveTest {

    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    private val drive = GoogleDrive("http://127.0.0.1:${server.localPort}/files")
    private lateinit var request: List<String>

    @After
    fun stop() = server.close()

    /** Answers the next request with [body] and keeps its lines in [request]. */
    private fun answer(status: Int, body: String) = thread {
        server.accept().use { socket ->
            val lines = socket.getInputStream().bufferedReader()
            request = generateSequence { lines.readLine()?.takeIf { it.isNotEmpty() } }.toList()
            socket.getOutputStream().write("HTTP/1.1 $status X\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body".toByteArray())
        }
    }

    @Test
    fun looksUpTheNewestFileByFolderAndName() {
        val serving = answer(200, """{"files": [{"id": "file-1", "size": "225280", "sha256Checksum": "abc", "modifiedTime": "2026-12-14T22:58:24.000Z"}]}""")
        assertEquals(DriveFile("file-1", 225280, "abc"), drive.latestLedger("folder-123", "token"))
        serving.join()
        val address = URLDecoder.decode(request.first(), "UTF-8")
        assertTrue(address, address.startsWith("GET "))
        assertTrue(address, "q=name = 'carteira.db' and 'folder-123' in parents and trashed = false" in address)
        assertTrue(address, "orderBy=modifiedTime desc" in address)
        assertTrue(request.any { it == "Authorization: Bearer token" })
    }

    @Test
    fun anEmptyFolderHasNoFile() {
        answer(200, """{"files": []}""")
        assertNull(drive.latestLedger("folder-123", "token"))
    }

    @Test
    fun downloadsTheContent() {
        val serving = answer(200, "content")
        assertEquals("content", drive.download(DriveFile("file-1", 7, "abc"), "token") { it.bufferedReader().readText() })
        serving.join()
        assertTrue(request.first(), request.first().startsWith("GET /files/file-1?alt=media"))
    }

    @Test
    fun explainsFailures() {
        answer(401, "{}").also { assertThrows(DriveTokenRejected::class.java) { drive.latestLedger("folder-123", "token") } }.join()
        answer(403, """{"error": {"message": "Drive API is disabled"}}""")
        val error = assertThrows(IllegalStateException::class.java) { drive.latestLedger("folder-123", "token") }
        assertEquals("Google Drive: Drive API is disabled (HTTP 403)", error.message)
    }

    @Test
    fun takesTheFolderIdFromALink() {
        assertEquals("1AbC_d-EfGhIj", GoogleDrive.folderIdOf("https://drive.google.com/drive/u/0/folders/1AbC_d-EfGhIj?usp=sharing"))
        assertEquals("1AbC_d-EfGhIj", GoogleDrive.folderIdOf(" 1AbC_d-EfGhIj "))
        assertNull(GoogleDrive.folderIdOf("https://drive.google.com/drive/my-drive"))
        assertNull(GoogleDrive.folderIdOf("x' or name = 'y"))
    }
}
