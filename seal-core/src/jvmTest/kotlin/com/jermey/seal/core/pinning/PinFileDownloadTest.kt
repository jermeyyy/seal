package com.jermey.seal.core.pinning

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class PinFileDownloadTest {
    private val server = MockWebServer()

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.shutdown()

    private fun download() = runBlocking { downloadPinFile(server.url("/pins.json").toString()) }

    @Test
    fun returnsTheBody() {
        server.enqueue(MockResponse().setBody("pins"))
        assertContentEquals("pins".encodeToByteArray(), download())
    }

    @Test
    fun failsOnHttpError() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("missing"))
        assertFailsWith<IOException> { download() }
    }

    @Test
    fun refusesOversizedFiles() {
        server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(MAX_PIN_FILE_BYTES + 1))))
        assertFailsWith<IOException> { download() }
    }
}
