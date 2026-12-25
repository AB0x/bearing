package com.ab0x.bearing.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable fun Txt(s: String, style: TextStyle = T.body, color: Color = LocalInk.current.text, m: Modifier = Modifier, align: TextAlign? = null, lines: Int = Int.MAX_VALUE) = Text(s, m, color, style = style, textAlign = align, maxLines = lines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)

private val Tag = RoundedCornerShape(10.dp)

/** Filled when it is the main thing to do on the screen, outlined otherwise. */
@Composable
fun Act(label: String, main: Boolean = false, m: Modifier = Modifier, on: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    val i = LocalInk.current; val fill = if (main || on) i.beam else Color.Transparent; val ink = if (main || on) i.onBeam else i.text
    Box(m.heightIn(min = 54.dp).clip(Tag).background(fill).then(if (main || on) Modifier else Modifier.border(1.5.dp, i.line, Tag)).clickable(enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = click).alpha(if (enabled) 1f else .45f).padding(horizontal = 14.dp, vertical = 8.dp), Alignment.Center) { Txt(label, T.strong, ink, align = TextAlign.Center) }
}
private fun Modifier.alpha(a: Float) = this.then(Modifier.graphicsLayer { alpha = a })

@Composable
fun Choice(options: List<String>, at: Int, m: Modifier = Modifier, pick: (Int) -> Unit) {
    val i = LocalInk.current
    Row(m.fillMaxWidth().clip(Tag).background(i.raised).padding(4.dp).selectableGroup()) { options.forEachIndexed { k, s -> val sel = k == at
        Box(Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(7.dp)).background(if (sel) i.text else Color.Transparent).selectable(sel, role = androidx.compose.ui.semantics.Role.RadioButton) { pick(k) }.padding(horizontal = 6.dp), Alignment.Center) { Txt(s, T.strong, if (sel) i.ground else i.text, align = TextAlign.Center) } } }
}

@Composable
fun Switcher(title: String, about: String, on: Boolean, set: (Boolean) -> Unit) {
    val i = LocalInk.current
    Row(Modifier.fillMaxWidth().toggleable(on, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = set).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) { Txt(title, T.strong); Txt(about, T.small, i.dim) }
        Switch(on, null, colors = SwitchDefaults.colors(checkedThumbColor = i.onBeam, checkedTrackColor = i.beam, checkedBorderColor = i.beam, uncheckedThumbColor = i.dim, uncheckedTrackColor = i.raised, uncheckedBorderColor = i.line)) }
}

@Composable
fun Field(label: String, value: String, hint: String, m: Modifier = Modifier, keys: KeyboardOptions = KeyboardOptions.Default, style: TextStyle = T.body, done: () -> Unit = {}, set: (String) -> Unit) {
    val i = LocalInk.current; val board = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Column(m.fillMaxWidth()) { Txt(label, T.strong, m = Modifier.padding(bottom = 6.dp))
        BasicTextField(value, set, Modifier.fillMaxWidth().semantics { contentDescription = label }, textStyle = style.copy(color = i.text), singleLine = true, cursorBrush = SolidColor(i.beam), keyboardOptions = keys, keyboardActions = KeyboardActions { board?.hide(); done() }) { inner ->
            Box(Modifier.clip(Tag).background(i.raised).border(1.5.dp, i.line, Tag).padding(14.dp, 14.dp)) { if (value.isEmpty()) Txt(hint, style, i.dim); inner() } } }
}

@Composable
fun TopBar(title: String, back: () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    val i = LocalInk.current
    Canvas(Modifier.size(48.dp).clip(Tag).clickable(onClickLabel = "Back", onClick = back).semantics { contentDescription = "Back" }) { val c = center; val s = 7.dp.toPx(); val p = Path().apply { moveTo(c.x + s * .4f, c.y - s); lineTo(c.x - s * .6f, c.y); lineTo(c.x + s * .4f, c.y + s) }; drawPath(p, i.text, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    Txt(title, T.head, m = Modifier.padding(start = 2.dp).semantics { heading() }, lines = 1)
}

@Composable
fun Page(title: String?, back: () -> Unit = {}, body: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().background(LocalInk.current.ground).safeDrawingPadding()) {
    if (title != null) Box(Modifier.padding(horizontal = 8.dp)) { TopBar(title, back) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), content = body)
}

/**
 * The dial. The beam is the belief itself: its reach in each direction is how likely that direction is, so a wide blue pool means
 * "not sure yet" and a narrow yellow beam means "that way". The top of the dial is the way the phone points.
 */
@Composable
fun Dial(ring: FloatArray?, bearing: Double?, other: Double?, halfWidth: Double, heading: Double, m: Modifier = Modifier, still: Boolean = false) {
    val i = LocalInk.current; val tm = rememberTextMeasurer(); val shown = remember { FloatArray(72) { .55f } }; var arrow by remember { mutableDoubleStateOf(bearing ?: 0.0) }; var face by remember { mutableDoubleStateOf(heading) }; var sure by remember { mutableFloatStateOf(0f) }; var frame by remember { mutableIntStateOf(0) }
    val r by rememberUpdatedState(ring); val b by rememberUpdatedState(bearing); val h by rememberUpdatedState(heading); val hw by rememberUpdatedState(halfWidth)
    fun near(a: Double, to: Double, k: Double) = com.ab0x.bearing.core.wrap360(a + com.ab0x.bearing.core.wrap180(to - a) * k)
    LaunchedEffect(Unit) { var then = 0L; while (true) withFrameNanos { t0 ->
        // Glide towards the newest answer, and draw nothing new once it is reached.
        val dt = if (then == 0L) .016 else ((t0 - then) / 1e9).coerceIn(.0, .5); then = t0; val k = if (still) 1f else (1 - exp(-dt / .16)).toFloat(); var move = 0f; val from = shown.copyOf()
        r?.let { q -> for (j in 0 until 72) { shown[j] += (q[j] - shown[j]) * k; move = max(move, abs(shown[j] - from[j])) } }
        b?.let { val a = near(arrow, it, k.toDouble()); if (abs(com.ab0x.bearing.core.wrap180(a - arrow)) > .05) arrow = a }
        val f = near(face, h, if (still) 1.0 else 1 - exp(-dt / .05)); if (abs(com.ab0x.bearing.core.wrap180(f - face)) > .05) face = f
        val t = if (r == null) 0f else (1 - (hw / 120)).coerceIn(0.0, 1.0).toFloat(); if (abs(t - sure) > .004f) sure += (t - sure) * k; if (move > .002f) frame++ } }
    Canvas(m.aspectRatio(1f)) {
        frame; val c = center; val rim = size.minDimension / 2 - 26.dp.toPx()
        fun at(deg: Double, rad: Float) = Offset(c.x + rad * sin(Math.toRadians(deg)).toFloat(), c.y - rad * cos(Math.toRadians(deg)).toFloat())
        val aligned = b != null && hw < 60 && abs(com.ab0x.bearing.core.wrap180(arrow - face)) < 18
        drawCircle(i.raised, rim, c)
        if (r != null) { val p = Path(); for (j in 0..72) { val v = shown[j % 72].coerceIn(0f, 1f); val o = at((j + .5) * 5 - face, rim * (.1f + .9f * sqrt(v))); if (j == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y) }; p.close(); drawPath(p, lerp(i.pool, i.beam, ((sure - .3f) / .2f).coerceIn(0f, 1f))) }
        for (d in 0 until 360 step 30) { val a = d - face; drawLine(i.line, at(a, rim - if (d % 90 == 0) 12.dp.toPx() else 6.dp.toPx()), at(a, rim), 1.6.dp.toPx()) }
        drawCircle(if (aligned) i.beam else i.line, rim, c, style = Stroke(if (aligned) 7.dp.toPx() else 1.6.dp.toPx()))
        val n = tm.measure("N", T.data.copy(color = i.dim)); val no = at(-face, rim + 15.dp.toPx()); val clash = b != null && abs(com.ab0x.bearing.core.wrap180(arrow)) < 14; if (!clash) drawText(n, topLeft = no - Offset(n.size.width / 2f, n.size.height / 2f))
        fun head(deg: Double, solid: Boolean) { val s = if (solid) 1f else .72f; val p = Path().apply { val a = at(deg, rim + 25.dp.toPx() * s); val w = 8.0 * s; val l = at(deg - w * 100 / (rim / density) * 1.4, rim + 3.dp.toPx()); val q = at(deg + w * 100 / (rim / density) * 1.4, rim + 3.dp.toPx()); moveTo(a.x, a.y); lineTo(l.x, l.y); lineTo(q.x, q.y); close() }; if (solid) drawPath(p, i.text) else drawPath(p, i.text, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round)) }
        if (b != null) { head(arrow - face, true); other?.let { head(it - face, false) } }
        // Me, facing the top of the dial.
        drawCircle(i.ground, 13.dp.toPx(), c); drawPath(Path().apply { val s = 8.dp.toPx(); moveTo(c.x, c.y - s); lineTo(c.x - s * .72f, c.y + s * .7f); lineTo(c.x, c.y + s * .35f); lineTo(c.x + s * .72f, c.y + s * .7f); close() }, i.text)
    }
}
