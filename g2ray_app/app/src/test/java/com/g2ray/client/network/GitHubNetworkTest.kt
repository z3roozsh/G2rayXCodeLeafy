package com.g2ray.client.network

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class GitHubNetworkTest {
    @Test
    fun startIsNotReplayedAfterRetryNowResponse() = runBlocking {
        withRetryFixture("/user/codespaces/fixture/start") { api, calls ->
            val response = api.startCodespace("fixture", "Bearer fixture-only")

            assertEquals(1, calls.get())
            assertEquals(503, response.code())
        }
    }

    @Test
    fun statusGetCanStillRecoverFromRetryNowResponse() = runBlocking {
        withRetryFixture("/user/codespaces/fixture") { api, calls ->
            val response = api.getCodespace("fixture", "Bearer fixture-only")

            assertEquals(2, calls.get())
            assertEquals("Available", response.body()?.state)
        }
    }

    private suspend fun withRetryFixture(
        path: String,
        check: suspend (GitHubCodespacesApiService, AtomicInteger) -> Unit
    ) {
        val calls = AtomicInteger()
        val client = OkHttpClient()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        try {
            server.createContext(path) { exchange ->
                exchange.requestBody.use { it.readBytes() }
                if (calls.incrementAndGet() == 1) {
                    exchange.responseHeaders.add("Retry-After", "0")
                    exchange.reply(503, """{"message":"Try again"}""")
                } else {
                    exchange.reply(200, """{"name":"fixture","state":"Available"}""")
                }
            }
            server.start()
            check(GitHubNetwork.createApiService(client, "http://127.0.0.1:${server.address.port}/"), calls)
        } finally {
            server.stop(0)
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    private fun HttpExchange.reply(status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        responseHeaders.set("Content-Type", "application/json")
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }
}
