package com.ab0x.bearing.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ab0x.bearing.device.Person
import kotlin.math.*

val Sample = FloatArray(72) { val d = abs(((it + .5) * 5 - 38 + 540) % 360 - 180); exp(-(d * d) / 700).toFloat() }
fun Person.shown() = name.ifBlank { "New person" }

@Composable
fun Home(people: List<Person>, active: Person?, find: (Person) -> Unit, go: (Screen) -> Unit, practise: () -> Unit, stop: () -> Unit) = Page(null) {
    val i = LocalInk.current
    if (people.isEmpty()) {
        Dial(Sample, 38.0, null, 24.0, 0.0, Modifier.fillMaxWidth().padding(top = 20.dp, start = 24.dp, end = 24.dp), still = true)
        Txt("Two phones that point to each other", T.title, m = Modifier.padding(top = 20.dp).semantics { heading() })
        Txt("Add the person once, while you are together. After that either of you can find the other, with or without a network.", color = i.dim, m = Modifier.padding(top = 10.dp, bottom = 22.dp))
        Act("Add someone", true, Modifier.fillMaxWidth()) { go(Screen.PAIR) }
        Act("Practise alone", m = Modifier.fillMaxWidth().padding(top = 10.dp), click = practise)
    } else {
        Txt("Who are you looking for?", T.title, m = Modifier.padding(top = 28.dp, bottom = 14.dp).semantics { heading() })
        people.forEach { p -> val on = p.id == active?.id
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(if (on) i.beam else i.raised).clickable { find(p) }.padding(20.dp, 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Txt(p.shown(), T.say, if (on) i.onBeam else i.text, lines = 1); Txt(if (on) "Searching now. Tap to return." else "Tap to find. They need to open your name too.", T.small, if (on) i.onBeam else i.dim) } } }
        if (active != null && active.id != "practice") Act("Stop searching and sharing", m = Modifier.fillMaxWidth().padding(bottom = 10.dp), click = stop)
        Act("Add someone", m = Modifier.fillMaxWidth()) { go(Screen.PAIR) }
        Act("Practise alone", m = Modifier.fillMaxWidth().padding(top = 10.dp), click = practise)
    }
    Spacer(Modifier.height(22.dp)); HorizontalDivider(color = i.line)
    for ((s, n) in listOf(Screen.HOW to "How it works", Screen.SETTINGS to "Settings")) { Txt(n, T.strong, m = Modifier.fillMaxWidth().clickable { go(s) }.padding(vertical = 17.dp)); HorizontalDivider(color = i.line) }
}
