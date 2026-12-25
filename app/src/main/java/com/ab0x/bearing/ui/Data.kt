package com.ab0x.bearing.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ab0x.bearing.device.*
import kotlin.math.*

/** Everything the phones hear, and what the maths makes of it. */
@Composable
fun Data(e: Engine, v: View, back: () -> Unit) = Page("Live data", back) {
    val i = LocalInk.current; val head by e.heading.collectAsStateWithLifecycle()
    Chart(v, head); Txt("Each dot is one guess about where they stand. Guesses that disagree with the signals die out. Solid line: your steps. Dashed line: theirs.", T.small, i.dim, Modifier.padding(top = 10.dp, bottom = 18.dp))
    Txt("Signals", T.head, m = Modifier.padding(bottom = 4.dp).semantics { heading() })
    v.links.forEach { l -> Row(Modifier.fillMaxWidth().padding(vertical = 11.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(end = 12.dp).size(10.dp).clip(CircleShape).then(if (l.live) Modifier.background(i.beam) else Modifier.border(1.5.dp, i.line, CircleShape))); Column(Modifier.weight(1f).padding(end = 10.dp)) { Txt(l.name, T.strong); Txt(l.detail, T.small, i.dim) }; Txt(l.value ?: "", T.head) }; HorizontalDivider(color = i.line.copy(alpha = .5f)) }
    Txt("What the maths has worked out", T.head, m = Modifier.padding(top = 22.dp, bottom = 4.dp).semantics { heading() })
    v.numbers.forEach { (k, x) -> Row(Modifier.fillMaxWidth().padding(vertical = 9.dp).semantics(mergeDescendants = true) {}) { Txt(k, T.small, i.dim, Modifier.weight(1f).padding(end = 12.dp)); Txt(x, T.data) }; HorizontalDivider(color = i.line.copy(alpha = .5f)) }
}

@Composable
private fun Chart(v: View, head: Double) {
    val i = LocalInk.current; val tm = rememberTextMeasurer(); val want = (v.estimate?.far ?: 20.0).coerceIn(8.0, 5000.0) * 1.25; var span by remember { mutableDoubleStateOf(want) }; if (want > span || want < span * .45) span = want
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(i.raised).semantics { contentDescription = "Map of guesses, with you in the middle" }) {
        val k = size.width / 2 / span; val c = center; val a = -Math.toRadians(head); val ca = cos(a); val sa = sin(a)
        fun at(x: Float, y: Float) = Offset((c.x + (x * ca + y * sa) * k).toFloat(), (c.y - (-x * sa + y * ca) * k).toFloat())
        val step = listOf(5, 10, 20, 50, 100, 200, 500, 1000, 2000).first { it >= span / 3 || it == 2000 }
        for (r in 1..3) { val rad = (r * step * k).toFloat(); drawCircle(i.line.copy(alpha = .7f), rad, c, style = Stroke(1.dp.toPx())); if (rad < size.width / 2 - 14.dp.toPx()) { val t = tm.measure("${r * step} m", T.small.copy(color = i.dim)); drawText(t, topLeft = Offset(c.x + 5.dp.toPx(), c.y - rad - t.size.height)) } }
        for (j in 0 until v.cloud.size / 2) drawCircle(i.beam.copy(alpha = .38f), 3.dp.toPx(), at(v.cloud[2 * j], v.cloud[2 * j + 1]))
        fun path(f: FloatArray, dash: Boolean) { if (f.size < 4) return; val p = Path(); for (j in 0 until f.size / 2) { val o = at(f[2 * j], f[2 * j + 1]); if (j == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }; if (!dash) p.lineTo(c.x, c.y); drawPath(p, i.text, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = if (dash) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 6.dp.toPx())) else null)) }
        path(v.myPath, false); if (v.estimate != null && v.estimate.halfWidth < 60) path(v.theirPath, true)
        v.estimate?.let { val b = Math.toRadians(it.bearing); val o = at((it.metres * sin(b)).toFloat(), (it.metres * cos(b)).toFloat()); drawCircle(i.ground, 9.dp.toPx(), o); drawCircle(i.beam, 6.5.dp.toPx(), o) }
        drawCircle(i.ground, 11.dp.toPx(), c); val s = 8.dp.toPx(); drawPath(Path().apply { moveTo(c.x, c.y - s); lineTo(c.x - s * .72f, c.y + s * .7f); lineTo(c.x, c.y + s * .35f); lineTo(c.x + s * .72f, c.y + s * .7f); close() }, i.text)
    }
}

@Composable
fun Setup(e: Engine, people: List<Person>, changed: () -> Unit, back: () -> Unit) = Page("Settings", back) {
    val i = LocalInk.current; val s = e.store; var me by remember { mutableStateOf(s.myName) }; var sat by remember { mutableStateOf(s.satellites) }; var relay by remember { mutableStateOf(s.relay) }; var buzz by remember { mutableStateOf(s.buzz) }; var snd by remember { mutableStateOf(s.sound) }; var srv by remember { mutableStateOf(s.server) }; var sure by remember { mutableStateOf<String?>(null) }
    Field("Your name, as others see it", me, "Your name") { me = it.take(24); s.myName = me }
    Spacer(Modifier.height(10.dp))
    Switcher("Satellites in no-network mode", "Satellites work without a SIM. Turn this off to save battery or when indoors.", sat) { sat = it; s.satellites = it; e.changed() }
    Switcher("Vibrate when facing them", "Taps quicken as you get closer.", buzz) { buzz = it; s.buzz = it }
    Switcher("Pass on other people's signals", "Your phone repeats locked messages it cannot read, so everyone's reach grows in a crowd.", relay) { relay = it; s.relay = it }
    Txt("Chirps for the last few metres", T.strong, m = Modifier.padding(top = 12.dp)); Txt("When they are near, the phones time sound between them. Silent chirps, 17 to 20 kHz, are too high for most adults, but young children and pets may hear them. Audible ones carry further through a crowd. Needs the microphone; nothing is recorded.", T.small, i.dim, Modifier.padding(top = 2.dp, bottom = 10.dp))
    Choice(listOf("Off", "Silent", "Audible"), snd.ordinal) { snd = SoundUse.entries[it]; s.sound = snd }
    Spacer(Modifier.height(20.dp)); Field("Your own relay server", srv, "Leave empty to use free public ones", keys = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done), done = { s.server = srv; e.changed() }) { srv = it; s.server = it }
    Txt("Online mode passes locked messages through a relay server. An MQTT server with TLS works, written as host:port. Both phones need the same one.", T.small, i.dim, Modifier.padding(top = 6.dp))
    if (people.isNotEmpty()) { Txt("People", T.head, m = Modifier.padding(top = 26.dp, bottom = 4.dp).semantics { heading() })
        people.forEach { p -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Txt(p.shown(), T.strong, m = Modifier.weight(1f)); Act(if (sure == p.id) "Tap again to remove" else "Remove", m = Modifier) { if (sure == p.id) { if (e.view.value?.person?.id == p.id) e.shut(); s.remove(p.id); changed() } else sure = p.id } } } }
}

@Composable
fun How(back: () -> Unit) = Page("How it works", back) {
    val i = LocalInk.current
    @Composable fun part(t: String, vararg b: String) { Txt(t, T.head, m = Modifier.padding(top = 20.dp, bottom = 6.dp).semantics { heading() }); b.forEach { Txt(it, m = Modifier.padding(bottom = 8.dp)) } }
    Txt("A phone can measure how far away another phone is, but a distance has no direction in it. Bearing works out the direction from how the distance changes as you both move.", color = i.dim)
    part("Reading the dial", "The top of the dial is the way your phone points. The beam shows where they may be. A wide blue pool means the phone is still unsure; a narrow yellow beam means go that way.", "The solid arrow is the best guess. A second, hollow arrow means two directions fit equally well, and walking a few steps will rule one out.")
    part("Getting a direction quickly", "Hold the phone at your chest and turn slowly in a circle. Your body blocks part of the signal, so it is strongest when you face them.", "Then walk. Ten steps, a corner, and ten more is enough for the maths to rule out most wrong directions. It helps a lot if one of you stays put.")
    part("No network", "Bluetooth: heard at roughly 30 to 100 m in a crowd, further in the open or with long-range radio. Gives a rough distance.", "Wi-Fi timing: phones that support it time a radio wave there and back, to within a metre or two. No router is needed.", "Sound: the phones chirp at each other, normally too high for adults to hear, and time the echo of an answer. Precise to a hand's width, for the last 10 to 30 m.", "Ultra-wideband: on phones that have it, exact distance and direction.", "Steps, compass and barometer: each phone counts its owner's path and tells the other, so one message is enough to catch up after a gap.", "Satellites: positioning needs no SIM. The phones also compare raw satellite signals, which cancels errors they share.")
    part("Online", "Everything above, plus positions sent over mobile data or Wi-Fi from any distance. If data is jammed but texts get through, use Text my position. The other person shares that text to Bearing, or taps the map link in it.")
    part("Before you split up", "Stand together, open each other's names, and tap We're side by side. This sets a common starting point, tunes the signal for your two phones, and lines up the barometers so the app can tell you about floors.")
    part("What to expect", "Crowds, steel and concrete bend radio and compasses. Treat the arrow as a strong hint and keep checking it as you walk. Do not rely on this app in an emergency.")
    part("Privacy", "Your phone can be found only while a search is running, only by the person whose name you opened, and a notification shows the whole time. It stops by itself after 6 hours.", "Messages are locked with keys made from your shared code. Relays and nearby phones cannot read them. A position you send as a text is ordinary text.")
}
