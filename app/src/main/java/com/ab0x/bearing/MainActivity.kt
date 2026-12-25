package com.ab0x.bearing

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ab0x.bearing.core.Code
import com.ab0x.bearing.core.TextFix
import com.ab0x.bearing.device.Engine
import com.ab0x.bearing.ui.*

class BearingApp : Application() { val engine by lazy { Engine(this) } }

class MainActivity : ComponentActivity() {
    private val e get() = (application as BearingApp).engine
    private var screen by mutableStateOf(Screen.HOME); private var given by mutableStateOf<String?>(null)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(); if (b == null) take(intent); else screen = Screen.entries[b.getInt("screen")]
        setContent { BearingTheme {
            val v by e.view.collectAsStateWithLifecycle(); var people by remember { mutableStateOf(e.store.people) }; val here = screen
            LaunchedEffect(here, v?.person) { people = e.store.people }
            LaunchedEffect(here == Screen.FIND) { if (here == Screen.FIND) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            val back = { if (here == Screen.DATA) screen = Screen.FIND else { if (here == Screen.FIND && v?.practice == true) e.shut(); screen = Screen.HOME } }
            BackHandler(here != Screen.HOME) { back() }
            when (here) {
                Screen.HOME -> Home(people, v?.person?.takeIf { v?.practice == false }, { e.open(it); screen = Screen.FIND }, { given = null; screen = it }, { e.practise(false); screen = Screen.FIND }, { e.shut() })
                Screen.PAIR -> key(given) { Pair(e.store, given, back) { e.open(it); screen = Screen.FIND } }
                Screen.FIND -> v?.let { Find(e, it, back) { screen = Screen.DATA } } ?: Waiting { screen = Screen.HOME }
                Screen.DATA -> v?.let { Data(e, it, back) } ?: Waiting { screen = Screen.HOME }
                Screen.HOW -> How(back)
                Screen.SETTINGS -> Setup(e, people, { people = e.store.people }, back)
            }
        } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("screen", screen.ordinal) }
    override fun onStart() { super.onStart(); e.visible(true) }
    override fun onStop() { super.onStop(); e.visible(false) }

    private fun take(i: Intent?) {
        i?.getStringExtra("screen")?.let { s -> Screen.entries.find { it.name == s }?.let { screen = it } }
        i?.getIntExtra("demo", -1)?.takeIf { it >= 0 }?.let { e.practise(true, it.coerceAtMost(300)) }
        val t = i?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT) ?: return; val p = TextFix.read(t)
        when { p != null && e.view.value != null -> { e.textFix(p); screen = Screen.FIND }
            p != null -> android.widget.Toast.makeText(this, "Open the person's name first, then share the position again.", android.widget.Toast.LENGTH_LONG).show()
            else -> Code.find(t)?.let { given = it; screen = Screen.PAIR } }
    }
}

/** The search ended elsewhere, for example from the notification. */
@Composable private fun Waiting(home: () -> Unit) { LaunchedEffect(Unit) { kotlinx.coroutines.delay(2500); home() }; Page(null) {} }
