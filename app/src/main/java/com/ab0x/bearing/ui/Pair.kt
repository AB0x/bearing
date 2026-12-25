package com.ab0x.bearing.ui

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ab0x.bearing.core.Code
import com.ab0x.bearing.core.Vault
import com.ab0x.bearing.device.*
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.*
import java.util.UUID
import java.util.concurrent.Executors

/** Shares one code between two phones. It works with no network at all, because the code passes from screen to camera or by voice. */
@Composable
fun Pair(store: Store, given: String?, back: () -> Unit, done: (Person) -> Unit) = Page("Add someone", back) {
    val i = LocalInk.current; val c = LocalContext.current; val sc = rememberCoroutineScope(); var tab by remember { mutableIntStateOf(if (given != null) 1 else 0) }
    var me by remember { mutableStateOf(store.myName) }; var who by remember { mutableStateOf("") }; val code = remember { Code.make() }; var typed by remember { mutableStateOf(given?.let(Code::show) ?: "") }; var busy by remember { mutableStateOf(false) }; var bad by remember { mutableStateOf<String?>(null) }
    fun add(raw: String, host: Boolean) { val k = Code.clean(raw); if (k == null) { bad = "A code has 10 letters and numbers. Check it and try again."; return }
        if (!host && k == code) { bad = "That is this phone's own code. Enter the one on their phone."; return }
        if (busy) return; busy = true; store.myName = me.ifBlank { store.myName }; sc.launch { val key = withContext(Dispatchers.Default) { Engine.hex(Vault.master(k)) }; val p = Person(UUID.randomUUID().toString(), who.trim(), k, key, host); store.save(p); done(p) } }
    Txt("One phone shows a code and the other enters it. You only do this once.", color = i.dim, m = Modifier.padding(bottom = 16.dp))
    Choice(listOf("Show my code", "Enter their code"), tab) { tab = it; bad = null }
    Spacer(Modifier.height(20.dp))
    if (tab == 0) {
        val q = remember(code) { QRCodeWriter().encode("bearing:$code", BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 2)) }
        Canvas(Modifier.fillMaxWidth(.72f).align(Alignment.CenterHorizontally).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).semantics { contentDescription = "Square code for the other phone to scan" }) { drawRect(Color.White); val s = size.width / q.width; for (y in 0 until q.height) for (x in 0 until q.width) if (q[x, y]) drawRect(Color(0xFF10204B), Offset(x * s, y * s), Size(s + .6f, s + .6f)) }
        Txt(Code.show(code), T.title, m = Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp, bottom = 14.dp).semantics { contentDescription = code.toList().joinToString(" ") })
        Act("Send the code", m = Modifier.fillMaxWidth()) { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Find me with Bearing. Add someone, then enter this code:\n${Code.show(code)}"), null)) }
    } else {
        Scanner { Code.find(it)?.let { k -> typed = Code.show(k); add(k, false) } }
        Spacer(Modifier.height(16.dp))
        Field("Their code", typed, "10 letters and numbers", keys = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done), style = T.say, done = { add(typed, false) }) { typed = it; bad = null }
        bad?.let { Txt(it, T.strong, i.alarm, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
    }
    Spacer(Modifier.height(20.dp)); Field("Their name", who, "Leave empty to use the name on their phone") { who = it.take(24) }
    Spacer(Modifier.height(16.dp)); Field("Your name, as they will see it", me, "Your name") { me = it.take(24) }
    Spacer(Modifier.height(22.dp)); Act(if (busy) "Adding" else if (tab == 0) "They have entered it" else "Add them", true, Modifier.fillMaxWidth(), enabled = !busy) { if (tab == 0) add(code, true) else add(typed, false) }
}

@Composable
private fun Scanner(found: (String) -> Unit) {
    val c = LocalContext.current; val i = LocalInk.current; val owner = LocalLifecycleOwner.current; var ok by remember { mutableStateOf(c.has(Manifest.permission.CAMERA)) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok = it }; val hit by rememberUpdatedState(found)
    if (!ok) { Act("Scan with the camera", m = Modifier.fillMaxWidth()) { ask.launch(Manifest.permission.CAMERA) }; return }
    val pool = remember { Executors.newSingleThreadExecutor() }; var prov by remember { mutableStateOf<ProcessCameraProvider?>(null) }; DisposableEffect(Unit) { onDispose { prov?.unbindAll(); pool.shutdown() } }
    AndroidView({ x -> PreviewView(x).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; val f = ProcessCameraProvider.getInstance(x)
        f.addListener({ runCatching { val p = f.get(); prov = p; val look = Preview.Builder().build().also { it.surfaceProvider = surfaceProvider }; val read = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build(); val main = ContextCompat.getMainExecutor(x); var once = false
            read.setAnalyzer(pool) { im -> val y = im.planes[0]; val w = y.rowStride; val d = ByteArray(y.buffer.remaining()).also { b -> y.buffer.get(b) }; val rows = minOf(im.height, d.size / w)
                val t = runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(d, w, rows, 0, 0, minOf(w, im.width), rows, false)))).text }.getOrNull(); im.close(); if (t != null && Code.find(t) != null) main.execute { if (!once) { once = true; hit(t) } } }
            p.unbindAll(); p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, look, read) } }, ContextCompat.getMainExecutor(x)) } },
        Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(12.dp)).background(i.raised).semantics { contentDescription = "Camera view. Point it at the square code on their phone." })
    Txt("Point this at the square on their phone, or type the code below.", T.small, i.dim, Modifier.padding(top = 8.dp))
}
