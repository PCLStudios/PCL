package com.pcl.chronoslock

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One row per offline voice language: install, progress, on/off, remove. Used on the Voice screen and in the setup wizard. */
@Composable
fun VoiceLangRows(compact: Boolean = false) {
    val status by VoskMic.status.collectAsState()
    val enabled by ChronosEngine.voskLangs.collectAsState()
    VoskMic.LANGS.forEachIndexed { i, l ->
        val st = status[l.id] ?: VoskMic.Status()
        val ready = st.state == VoskMic.State.READY
        if (i > 0) Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text2(l.label, if (ready && l.id in enabled) C.Green else C.Text, 13, bold = true, mono = false)
                if (!compact) Text2(l.note, C.Soft, 11, mono = false)
                when (st.state) {
                    VoskMic.State.READY -> Text2(if (l.id in enabled) "● installed and ON" else "installed, switched off", C.Dim, 11, mono = false)
                    VoskMic.State.DOWNLOADING -> Text2(st.message, C.Amber, 11, mono = false)
                    VoskMic.State.ERROR -> Text2(st.message, C.Red, 11, mono = false)
                    else -> Text2("about ${l.mb} MB", C.Dim, 11, mono = false)
                }
            }
            Spacer(Modifier.padding(4.dp))
            when (st.state) {
                VoskMic.State.READY -> {
                    Chip(if (l.id in enabled) "ON" else "OFF", l.id in enabled, C.Green) { ChronosEngine.toggleVoskLang(l.id) }
                    Spacer(Modifier.padding(3.dp))
                    Chip("✕", false, C.Red) { ChronosEngine.removeVoice(l.id) }
                }
                VoskMic.State.DOWNLOADING -> Text2("${(st.progress * 100).toInt()}%", C.Amber, 12, bold = true)
                else -> Chip(if (st.state == VoskMic.State.ERROR) "RETRY" else "INSTALL", false, C.Green) { ChronosEngine.installVoice(l.id) }
            }
        }
        if (st.state == VoskMic.State.DOWNLOADING) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth(), color = C.Amber, trackColor = C.Dim)
        }
    }
}

@Composable
fun VoicePanels() {
    val on by ChronosEngine.voskOn.collectAsState()
    val status by VoskMic.status.collectAsState()
    val lang by ChronosEngine.voiceLang.collectAsState()
    val multi by ChronosEngine.multiLang.collectAsState()
    val boost by ChronosEngine.micBoost.collectAsState()
    val source by ChronosEngine.micSource.collectAsState()
    val anyReady = status.values.any { it.state == VoskMic.State.READY }
    val google = ChronosEngine.googleAvailable()

    Panel(accent = if (anyReady && on) C.Green else if (!google) C.Red else C.Line) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text2("OFFLINE VOICE", if (anyReady && on) C.Green else C.Text, 14, bold = true, spacing = 1)
                Spacer(Modifier.height(4.dp))
                Text2("PCL's own voice recogniser. Works on every phone, even ones with no Google speech service, understands several languages at once, and never pauses your music.", C.Soft, 12, mono = false)
            }
            if (anyReady) { Spacer(Modifier.padding(6.dp)); Chip(if (on) "ON" else "OFF", on, C.Green) { ChronosEngine.setVoskOn(!on) } }
        }
        if (!google) {
            Spacer(Modifier.height(8.dp))
            Text2("This phone has no Google speech service, so PCL needs at least one voice language installed.", C.Red, 12, mono = false)
        }
        Spacer(Modifier.height(12.dp))
        VoiceLangRows()
        Spacer(Modifier.height(8.dp))
        Text2("Install two languages (for example English plus Hindi) and PCL listens for both at once. Use Wi-Fi: each is about 40 MB.", C.Dim, 11, mono = false)
    }

    Spacer(Modifier.height(10.dp))
    Panel {
        Text2("COMMAND LANGUAGES", C.Text, 14, bold = true, spacing = 1)
        Spacer(Modifier.height(4.dp))
        Text2("Say commands in Roman Urdu, Roman Hindi (Hinglish), Hindi, Urdu or Spanish and PCL understands. Examples: “time batao”, “torch jalao”, “gaana chalao”, “volume kam karo”, “enciende la linterna”, “pon música”.", C.Soft, 12, mono = false)
        Spacer(Modifier.height(8.dp))
        Chip(if (multi) "ON" else "OFF", multi, C.Green) { ChronosEngine.setMultiLang(!multi) }
    }

    Spacer(Modifier.height(10.dp))
    Panel {
        Text2("LANGUAGE & ACCENT (GOOGLE)", C.Text, 14, bold = true, spacing = 1)
        Spacer(Modifier.height(4.dp))
        Text2("Used when PCL listens with Google's speech service (whisper mode, the chatbot, or when offline voice is off). Pick the one closest to how you speak.", C.Soft, 12, mono = false)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("auto" to "AUTO", "en-US" to "ENGLISH US", "en-IN" to "ENGLISH INDIA", "en-GB" to "ENGLISH UK", "en-AU" to "ENGLISH AUS",
                "hi-IN" to "HINDI", "ur-PK" to "URDU", "es-ES" to "SPANISH", "es-MX" to "SPANISH MX").forEach { (tag, label) ->
                Chip(label, lang == tag, C.Cyan) { ChronosEngine.setVoiceLang(tag) }
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    Panel {
        Text2("MIC TUNING", C.Text, 14, bold = true, spacing = 1)
        Spacer(Modifier.height(4.dp))
        Text2("If PCL mishears you a lot, your phone's microphone may be quiet or over-filtered. Try RAW MIC and a higher boost.", C.Soft, 12, mono = false)
        Spacer(Modifier.height(8.dp))
        Text2("MICROPHONE", C.Dim, 10, spacing = 2)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "AUTO", 1 to "RAW MIC", 2 to "VOICE MODE").forEach { (v, label) -> Chip(label, source == v, C.Cyan) { ChronosEngine.setMicSource(v) } }
        }
        Spacer(Modifier.height(8.dp))
        Text2("BOOST (QUIET MICS)", C.Dim, 10, spacing = 2)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "AUTO", 1 to "OFF", 2 to "×2", 3 to "×4", 4 to "×6").forEach { (v, label) -> Chip(label, boost == v, C.Cyan) { ChronosEngine.setMicBoost(v) } }
        }
        Spacer(Modifier.height(6.dp))
        Text2("These apply to the offline voice.", C.Dim, 11, mono = false)
    }
}
