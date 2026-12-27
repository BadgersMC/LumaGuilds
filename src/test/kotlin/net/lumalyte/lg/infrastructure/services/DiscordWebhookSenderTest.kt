package net.lumalyte.lg.infrastructure.services

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DiscordWebhookSenderTest {
    @Test fun revokedDestinationCannotReceiveDelayedRetry() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val attempts = java.util.concurrent.atomic.AtomicInteger()
        val checked = java.util.concurrent.CountDownLatch(1)
        server.createContext("/") { exchange ->
            exchange.use {
                attempts.incrementAndGet()
                it.responseHeaders.set("Retry-After", "0")
                it.sendResponseHeaders(429, -1)
            }
        }
        server.start()
        try {
            val sender = DiscordWebhookSender { _, _ -> checked.countDown() }
            sender("http://127.0.0.1:${server.address.port}/revoked", "private")
            kotlin.test.assertTrue(checked.await(5, TimeUnit.SECONDS))
            assertEquals(1, attempts.get())
        } finally { server.stop(0) }
    }

    @Test fun rateLimitRetriesOnceAndPermanentErrorsStop() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val received = LinkedBlockingQueue<String>()
        server.createContext("/") { exchange ->
            exchange.use {
                received.add(it.requestBody.bufferedReader().readText())
                it.responseHeaders.set("Retry-After", "1")
                it.sendResponseHeaders(if (it.requestURI.path == "/limit") 429 else 400, -1)
            }
        }
        server.start()
        try {
            val sender = DiscordWebhookSender()
            val url = "http://127.0.0.1:${server.address.port}"
            sender("$url/limit", "WOT")
            assertEquals("WOT", received.poll(3, TimeUnit.SECONDS))
            assertEquals("WOT", received.poll(3, TimeUnit.SECONDS))
            sender("$url/invalid", "bad")
            assertEquals("bad", received.poll(3, TimeUnit.SECONDS))
            assertNull(received.poll(1500, TimeUnit.MILLISECONDS))
        } finally { server.stop(0) }
    }
}
