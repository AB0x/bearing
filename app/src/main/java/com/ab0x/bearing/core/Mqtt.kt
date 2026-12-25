package com.ab0x.bearing.core

import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** The smallest MQTT 3.1.1 client that does the job: connect, listen to one topic, send to another, reconnect by itself. */
class Mqtt(val host: String, val port: Int, private val listen: String, private val say: String, private val onState: (String) -> Unit, private val onData: (ByteArray) -> Unit) {
    @Volatile private var run = true; @Volatile private var sock: Socket? = null
    @Volatile var up = false; private set
    private val box = LinkedBlockingQueue<ByteArray>(4)
    private val th = Thread({ var wait = 2000L; while (run) { val t = System.nanoTime(); runCatching { talk() }.onFailure { if (run) onState(it.message?.take(60) ?: it.javaClass.simpleName) }; up = false; runCatching { sock?.close() }
        if (System.nanoTime() - t > 30e9) wait = 2000; if (run) runCatching { Thread.sleep(wait) }; wait = (wait * 2).coerceAtMost(30_000) } }, "mqtt-$host").apply { isDaemon = true; start() }

    /** Queues the newest message. Old ones are dropped, since only the latest position matters. */
    fun send(b: ByteArray) { if (!up) return; while (!box.offer(b)) box.poll() }
    fun stop() { run = false; runCatching { sock?.close() }; th.interrupt() }

    private fun talk() {
        onState("Connecting")
        // A name can stand for several addresses and some may be out of order, so each is tried in turn.
        var why: Exception? = null; val raw = InetAddress.getAllByName(host).firstNotNullOfOrNull { a -> val t = Socket(); try { t.connect(InetSocketAddress(a, port), 5000); t } catch (e: Exception) { why = Exception("${a.hostAddress}: ${e.message}"); runCatching { t.close() }; null } } ?: throw why ?: Exception("No address")
        raw.tcpNoDelay = true
        val s = if (port == 1883) raw else ((SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, host, port, true) as SSLSocket).also { sock = it; it.soTimeout = 10_000
            // Makes the handshake itself refuse a certificate that belongs to another host.
            it.sslParameters = it.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }; it.startHandshake() }
        sock = s; s.soTimeout = 10_000; val o = s.getOutputStream(); val i = DataInputStream(s.getInputStream().buffered())
        val id = "b" + java.util.UUID.randomUUID().toString().replace("-", "").take(20)
        packet(o, 0x10, str("MQTT") + byteArrayOf(4, 2, 0, 30) + str(id))
        val (t, b) = read(i); if (t shr 4 != 2 || b.size < 2 || b[1].toInt() != 0) error("Refused by $host")
        packet(o, 0x82, byteArrayOf(0, 1) + str(listen) + byteArrayOf(0))
        up = true; onState("Connected"); s.soTimeout = 50_000
        val writer = Thread { runCatching { var last = System.nanoTime(); while (run && !s.isClosed) { val m = box.poll(5, TimeUnit.SECONDS); if (m != null) { packet(o, 0x30, str(say) + m); last = System.nanoTime() } else if (System.nanoTime() - last > 15e9) { packet(o, 0xC0, ByteArray(0)); last = System.nanoTime() } } }.onFailure { runCatching { s.close() } } }.apply { isDaemon = true; start() }
        try { while (run) { val (k, d) = read(i); if (k shr 4 == 3) { val n = ((d[0].toInt() and 255) shl 8) or (d[1].toInt() and 255); val skip = 2 + n + if (k and 6 != 0) 2 else 0; if (d.size > skip) onData(d.copyOfRange(skip, d.size)) } } } finally { up = false; writer.interrupt() }
    }
    private fun str(s: String) = s.toByteArray().let { byteArrayOf((it.size shr 8).toByte(), it.size.toByte()) + it }
    @Synchronized private fun packet(o: OutputStream, type: Int, body: ByteArray) { var n = body.size; val h = ArrayList<Byte>(); h.add(type.toByte()); do { var d = n and 127; n = n shr 7; if (n > 0) d = d or 128; h.add(d.toByte()) } while (n > 0); o.write(h.toByteArray() + body); o.flush() }
    private fun read(i: DataInputStream): Pair<Int, ByteArray> { val t = i.readUnsignedByte(); var n = 0; var sh = 0; do { val d = i.readUnsignedByte(); n = n or ((d and 127) shl sh); sh += 7 } while (d and 128 != 0 && sh < 28); if (n > 65536) error("Bad data"); return t to ByteArray(n).also(i::readFully) }
}
