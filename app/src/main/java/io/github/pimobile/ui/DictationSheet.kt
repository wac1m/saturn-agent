package io.github.pimobile.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pimobile.device.TinyAsr
import io.github.pimobile.device.TinyAsrPack
import io.github.pimobile.ui.components.PhIcon
import io.github.pimobile.ui.components.PhIcons
import io.github.pimobile.ui.theme.Ph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Dictation: pick the engine (on-device tinyasr, the default, or the
 * phone's recognizer), the model pack and language, and download models.
 */
@Composable
fun DictationSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    var tick by remember { mutableStateOf(0) }
    var backend by remember { mutableStateOf(TinyAsr.backend(ctx)) }
    var pack by remember { mutableStateOf(TinyAsr.selectedPack(ctx)) }
    var lang by remember { mutableStateOf(TinyAsr.selectedLanguage(ctx, pack)) }
    var paragraphs by remember { mutableStateOf(TinyAsr.paragraphs(ctx)) }
    var showPacks by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val ready = remember(tick, pack.file) { TinyAsr.isReady(ctx, pack) }
    val paraReady = remember(tick) { TinyAsr.hasPara(ctx) }

    fun downloadPack(p: TinyAsrPack) {
        if (busy != null) return
        busy = p.file to 0f
        error = null
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                runCatching {
                    TinyAsr.download(ctx, p) { prog -> main.post { busy = p.file to prog } }
                }.exceptionOrNull()
            }
            busy = null
            if (err != null) error = err.message ?: "Couldn't download the model"
            tick++
        }
    }

    fun enableParagraphs(on: Boolean) {
        if (!on) {
            paragraphs = false
            TinyAsr.setParagraphs(ctx, false)
            return
        }
        if (paraReady) {
            paragraphs = true
            TinyAsr.setParagraphs(ctx, true)
            return
        }
        if (busy != null) return
        busy = "para" to 0f
        error = null
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                runCatching {
                    TinyAsr.downloadPara(ctx) { prog -> main.post { busy = "para" to prog } }
                }.exceptionOrNull()
            }
            busy = null
            if (err == null) {
                paragraphs = true
                TinyAsr.setParagraphs(ctx, true)
            } else error = err.message ?: "Couldn't download the paragraph model"
            tick++
        }
    }

    PhSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            SheetTitle("Dictation", "TinyASR is Saturn's default voice input. It runs fully on your phone, offline, once its model is downloaded.")

            Group("Engine") {
                Item(PhIcons.Mic, "On-device tinyasr", "Private and offline · " + pack.title,
                    tint = if (backend == "tinyasr") Ph.Amber else Ph.TextSoft,
                    trailing = { if (backend == "tinyasr") PhIcon(PhIcons.Check, Ph.Amber, 16.dp, "Selected") }) {
                    backend = "tinyasr"
                    TinyAsr.setBackend(ctx, "tinyasr")
                    tick++
                }
                Divider()
                Item(PhIcons.Speaker, "Phone recognizer", "Android's speech service (may use the network)",
                    tint = if (backend == "phone") Ph.Amber else Ph.TextSoft,
                    trailing = { if (backend == "phone") PhIcon(PhIcons.Check, Ph.Amber, 16.dp, "Selected") }) {
                    backend = "phone"
                    TinyAsr.setBackend(ctx, "phone")
                    tick++
                }
            }

            if (backend == "tinyasr") {
                Group("Language model") {
                    Item(PhIcons.Book, pack.title,
                        if (ready) "Downloaded · tap to change model" else "Not downloaded · tap to change model",
                        tint = Ph.Amber) { showPacks = !showPacks }
                    if (showPacks) {
                        Divider()
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                            items(TinyAsr.packs, key = { it.file }) { p ->
                                val selected = p.file == pack.file
                                val pReady = TinyAsr.isReady(ctx, p)
                                Row(Modifier.fillMaxWidth().clickable {
                                    TinyAsr.setPack(ctx, p.file)
                                    pack = p
                                    lang = TinyAsr.selectedLanguage(ctx, p)
                                    showPacks = false
                                    tick++
                                }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(p.title, style = Ph.title.copy(fontSize = 14.sp, color = if (selected) Ph.Amber else Ph.Text))
                                        Text(if (pReady) "Downloaded" else "${p.sizeMb.toInt()} MB",
                                            style = Ph.monoSmall.copy(fontSize = 11.sp, color = if (pReady) Ph.Green else Ph.Muted))
                                    }
                                    if (selected) PhIcon(PhIcons.Check, Ph.Amber, 16.dp, "Selected")
                                }
                            }
                        }
                    }
                }

                if (!ready) {
                    val b = busy
                    Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        PrimaryButton(
                            if (b != null && b.first == pack.file) "Downloading… ${(b.second * 100).toInt()}%" else "Download ${pack.sizeMb.toInt()} MB model",
                            enabled = b == null,
                        ) { downloadPack(pack) }
                    }
                } else if (pack.languages.size > 1) {
                    Group("Language") {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pack.languages.forEach { code ->
                                val on = code == lang
                                Box(Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) Ph.Amber else Ph.Chip)
                                    .clickable {
                                        lang = code
                                        TinyAsr.setLanguage(ctx, code)
                                    }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                    Text(TinyAsr.langName(code), style = Ph.title.copy(fontSize = 13.sp, color = if (on) Ph.AmberInk else Ph.Text))
                                }
                            }
                        }
                    }
                }

                Group("Formatting") {
                    Toggle(PhIcons.Book, "Paragraphs & line breaks",
                        if (paraReady) "Uses the tinypar model" else "Downloads the 0.7 MB tinypar model",
                        paragraphs) { enableParagraphs(it) }
                }
            }

            val b = busy
            if (b != null && b.first == "para") {
                Text("Downloading paragraphs… ${(b.second * 100).toInt()}%",
                    style = Ph.monoSmall.copy(color = Ph.Amber), modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            error?.let {
                Text(it, style = Ph.monoSmall.copy(color = Ph.Red), modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            Text("Models come from TelegramMessenger/TinyASR on Hugging Face. TinyASR is Apache-2.0; speech never leaves your phone with the on-device engine.",
                style = Ph.monoSmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
        }
    }
}
