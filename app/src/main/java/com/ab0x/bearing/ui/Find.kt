package com.ab0x.bearing.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ab0x.bearing.core.*
import com.ab0x.bearing.core.Guide.Say.*
import com.ab0x.bearing.device.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

fun metres(v: Double) = if (v < 995) "${if (v < 30) v.roundToInt().coerceAtLeast(1) else (v / 5).roundToInt() * 5} m" else "%.1f km".format(v / 1000)
fun ago(s: Double) = if (s < 60) "${s.roundToInt()} seconds ago" else if (s < 5400) "${(s / 60).roundToInt()} min ago" else "${(s / 3600).roundToInt()} hours ago"

private fun String.big() = replaceFirstChar { it.uppercase() }

private fun sentence(v: View, n: String) = when (v.say) {
    LISTENING -> "Listening for $n. Ask them to open Bearing and tap your name."
    LOST -> "Lost touch with $n. This is where they were ${ago(v.silent ?: 0.0)}, counting your steps since."
    COMPASS -> "The compass is unsure here. Move the phone in a figure of eight."
    HERE -> "${n.big()} is within a few steps. Look up."
    TWO_WAYS -> "Two directions fit. Walk 10 steps along the solid arrow to settle it."
    SPIN -> "Hold the phone at your chest and turn slowly in a full circle."
    WALK -> "Walk 10 steps, turn a corner, and walk 10 more."
    AHEAD -> "Straight ahead"; SLIGHT_LEFT -> "Ahead, a little left"; SLIGHT_RIGHT -> "Ahead, a little right"; LEFT -> "Turn left"; RIGHT -> "Turn right"; BEHIND -> "Turn around"
}

@Composable
fun Find(e: Engine, v: View, back: () -> Unit, data: () -> Unit) {
    val i = LocalInk.current; val c = LocalContext.current; val head by e.heading.collectAsStateWithLifecycle(); val n = if (v.practice) "your practice partner" else v.person.name.ifBlank { v.theirName ?: "the other phone" }; val est = v.estimate
    var online by remember(v.online) { mutableStateOf(v.online) }
    // Taps quicken as the gap closes, so the phone can guide without being looked at.
    val now by rememberUpdatedState(v)
    LaunchedEffect(Unit) { while (true) { val q = now.estimate; if (e.store.buzz && q != null && q.halfWidth < 50 && now.say !in listOf(LISTENING, LOST, HERE) && abs(wrap180(q.bearing - e.heading.value)) < 18) { e.beacon.tap(q.metres < 10); delay((q.metres * 35).toLong().coerceIn(280, 1600)) } else delay(250) } }
    Column(Modifier.fillMaxSize().background(i.ground).safeDrawingPadding()) {
        Box(Modifier.padding(horizontal = 8.dp)) { TopBar(n.big(), back) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(when { v.practice -> "Pretend signals. Your real steps and turns count."; v.silent == null -> "Not heard yet"; v.via.isEmpty() -> "Last heard ${ago(v.silent)}"; else -> "Hearing them by ${v.via.joinToString(", ")}" }, T.small, i.dim, Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp))
            if (!v.practice) { Needs(e); Choice(listOf("No network", "Online"), if (online) 1 else 0) { online = it == 1; e.mode(online) } }
            Dial(est?.ring, est?.bearing, est?.other, est?.halfWidth ?: 180.0, head, Modifier.widthIn(max = 380.dp).fillMaxWidth(if (v.practice) .96f else .9f).padding(top = 8.dp).semantics { contentDescription = if (est == null) "No direction yet" else "${metres(est.metres)}. ${sentence(v, n)}" })
            Row(verticalAlignment = Alignment.Bottom) { val t = est?.let { metres(it.metres) } ?: "? m"; Txt(t.substringBefore(" "), T.huge, if (est == null) i.dim else i.text); Txt(t.substringAfter(" "), T.title, i.dim, Modifier.padding(start = 6.dp, bottom = 13.dp)) }
            Txt(buildString { append(if (est == null) "No distance yet" else if (metres(est.near) == metres(est.far)) "Give or take a metre" else "Between ${metres(est.near)} and ${metres(est.far)}"); v.rise?.let { r -> if (abs(r) > 2) append(if (r > 0) ", about ${r.roundToInt()} m above you" else ", about ${-r.roundToInt()} m below you") } }, T.small, i.dim, align = TextAlign.Center)
            Txt(sentence(v, n), T.say, m = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, align = TextAlign.Center)
            if (!v.practice && v.theirWord != Word.NONE) Txt(if (v.theirWord == Word.WAITING) "${n.big()} is staying put for you" else "${n.big()} is walking to you", T.strong, i.beam.takeIf { i.dark } ?: i.text, Modifier.padding(top = 4.dp), TextAlign.Center)
            else if (!v.theyHold) Txt("Their phone is in a pocket or bag, so their steps are a rougher guess.", T.small, i.dim, Modifier.padding(top = 4.dp), TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            if (!v.practice) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Act("I'm coming", m = Modifier.weight(1f), on = v.myWord == Word.COMING) { e.say(Word.COMING) }; Act("I'll stay put", m = Modifier.weight(1f), on = v.myWord == Word.WAITING) { e.say(Word.WAITING) } }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Act(if (v.iRing) "Stop their ring" else "Ring their phone", m = Modifier.weight(1f), on = v.iRing) { e.ringThem(!v.iRing) }; Act("Flash my screen", m = Modifier.weight(1f)) { e.flash(true) } }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Act("We're side by side", m = Modifier.weight(1f)) { e.sideBySide() }; Act("Text my position", m = Modifier.weight(1f)) { textPlace(c, e) } }
                Txt("Tap We're side by side before you split up. Both phones then count steps from the same spot, which keeps working even where no signal reaches.", T.small, i.dim, Modifier.padding(top = 10.dp))
            }
            Act("Live data", m = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 28.dp), click = data)
        }
    }
    if (v.flashing) Flash(n) { e.flash(false) }
    if (v.ringing) Column(Modifier.fillMaxSize().background(i.beam).safeDrawingPadding().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) { Txt("${n.big()} is looking for you", T.title, i.onBeam, align = TextAlign.Center); Txt("Hold your phone up high.", T.say, i.onBeam, Modifier.padding(top = 10.dp, bottom = 30.dp), TextAlign.Center)
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(i.onBeam).clickable { e.hush() }.padding(18.dp), Alignment.Center) { Txt("Stop ringing", T.strong, i.beam) } }
}

@Composable
private fun Flash(n: String, off: () -> Unit) {
    var on by remember { mutableStateOf(true) }; LaunchedEffect(Unit) { while (true) { delay(400); on = !on } }; val a = Color(0xFFFFC83D); val b = Color(0xFF10204B)
    Column(Modifier.fillMaxSize().background(if (on) a else b).clickable(onClickLabel = "Stop flashing", onClick = off).safeDrawingPadding().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) { Txt("Hold it up high", T.title.copy(fontSize = 44.sp, lineHeight = 48.sp), if (on) b else a, align = TextAlign.Center); Txt("Tap anywhere to stop", T.strong, if (on) b else a, Modifier.padding(top = 20.dp)) }
}

private fun textPlace(c: Context, e: Engine) = e.myPlace { p ->
    if (p == null) android.widget.Toast.makeText(c, "No position yet. Satellites need open sky for about a minute.", android.widget.Toast.LENGTH_LONG).show()
    else c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, TextFix.write(p, SimpleDateFormat("HH:mm", Locale.US).format(Date()))), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

/** Whatever is still switched off, with the button that fixes it. */
@Composable
private fun Needs(e: Engine) {
    val c = LocalContext.current; val i = LocalInk.current; var miss by remember { mutableStateOf(Access.missing(c)) }; var asked by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked++; miss = Access.missing(c); e.changed() }
    LaunchedEffect(Unit) { if (Access.Fix.PERMISSION in miss) ask.launch(Access.all.toTypedArray()); while (true) { delay(1500); miss = Access.missing(c) } }
    val m = miss.firstOrNull() ?: return
    val (t, b) = when (m) { Access.Fix.PERMISSION -> "Bearing needs nearby devices and precise location to hear their phone." to "Allow"; Access.Fix.BLUETOOTH -> "Bluetooth is off. It is the main way to find them without a network." to "Turn on Bluetooth"; Access.Fix.LOCATION -> "Location is off. Android blocks nearby scanning until it is on." to "Turn on location"; Access.Fix.WIFI -> "Wi-Fi is off. Turn it on to measure distance, even with no network to join." to "Turn on Wi-Fi" }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(12.dp)).background(i.raised).padding(16.dp)) { Txt(t, T.strong); Act(b, true, Modifier.fillMaxWidth().padding(top = 12.dp)) {
        when (m) { Access.Fix.PERMISSION -> if (asked < 2) ask.launch(Access.all.toTypedArray()) else c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", c.packageName, null)))
            Access.Fix.BLUETOOTH -> c.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); Access.Fix.LOCATION -> c.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); Access.Fix.WIFI -> c.startActivity(Intent(Settings.Panel.ACTION_WIFI)) } } }
}
