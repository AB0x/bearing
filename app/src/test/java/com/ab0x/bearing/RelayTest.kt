package com.ab0x.bearing

import com.ab0x.bearing.core.Mqtt
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Talks to the real public relays, so it only runs when asked: RELAYS=1. */
class RelayTest {
    private fun roundTrip(host: String): String {
        val t = "bearing1/test-" + UUID.randomUUID(); val got = CountDownLatch(1); val state = java.util.concurrent.CopyOnWriteArraySet<String>()
        val a = Mqtt(host, 8883, "$t/a", "$t/b", { state += it }) {}; val b = Mqtt(host, 8883, "$t/b", "$t/a", {}) { if (String(it) == "found") got.countDown() }
        try { for (i in 0 until 25) { a.send("found".toByteArray()); if (got.await(1, TimeUnit.SECONDS)) return "ok" }; return "failed: $state" } finally { a.stop(); b.stop() }
    }
    @Test fun aMessageCrosses() { assumeTrue(System.getenv("RELAYS") == "1"); val r = listOf("broker.hivemq.com", "broker.emqx.io").associateWith(::roundTrip); println("RELAYS $r"); assertTrue(r.toString(), r.values.any { it == "ok" }) }
}
