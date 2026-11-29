package com.pcl.chronoslock

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

private fun micGranted(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
private fun batteryOk(ctx: Context) = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

private fun open(ctx: Context, i: Intent) { runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

/**
 * First-run setup. Microphone, offline voice and "display over other apps" are strongly recommended (every step has a
 * skip button), and the battery step keeps the mic alive on phones that kill background apps.
 * Runs once for new installs and once for people updating from an older version.
 */
@Composable
fun SetupWizard(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var step by remember { mutableStateOf(0) }
    val last = 5
    var mic by remember { mutableStateOf(micGranted(ctx)) }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var battery by remember { mutableStateOf(batteryOk(ctx)) }
    var sel by remember { mutableStateOf(ChronosEngine.voskLangs.value) }
    val status by VoskMic.status.collectAsState()
    val voiceReady = status.values.any { it.state == VoskMic.State.READY }
    val downloading = status.values.any { it.state == VoskMic.State.DOWNLOADING }
    val google = ChronosEngine.googleAvailable()

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        mic = ok
        if (ok) startChronosService(ctx)
    }

    // permissions are granted in other screens, so keep looking
    LaunchedEffect(Unit) {
        while (true) { mic = micGranted(ctx); overlay = Settings.canDrawOverlays(ctx); battery = batteryOk(ctx); delay(600) }
    }
    // no Google speech service on this phone: start fetching the offline voice right away
    LaunchedEffect(step) { if (step == 2 && !google && !voiceReady && !downloading) ChronosEngine.ensureVoice() }

    val ready = when (step) { 1 -> mic; 2 -> voiceReady; 3 -> overlay; 4 -> battery; else -> true }
    val skippable = step in 1..4 && !ready

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        AppBackground {
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 30.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    for (i in 0..last) {
                        Box(Modifier.padding(horizontal = 4.dp).size(if (i == step) 20.dp else 8.dp, 8.dp).clip(CircleShape)
                            .background(if (i <= step) C.Cyan else C.Dim))
                    }
                }
                Spacer(Modifier.height(18.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    when (step) {
                        0 -> {
                            ScreenTitle("WELCOME TO PCL", "A quick setup so everything works the first time.")
                            Panel(accent = C.Cyan) {
                                Text2("We'll set up four things:", C.Text, 14, mono = false)
                                Spacer(Modifier.height(6.dp))
                                Text2("1.  Microphone", C.Soft, 13, mono = false)
                                Text2("2.  Voice (works on every phone, in several languages)", C.Soft, 13, mono = false)
                                Text2("3.  Display over other apps (so programs can open Spotify and more)", C.Soft, 13, mono = false)
                                Text2("4.  Background running (so she keeps listening)", C.Soft, 13, mono = false)
                                Spacer(Modifier.height(8.dp))
                                Text2("Every step has a skip button, and you can run this again from the Guide.", C.Dim, 12, mono = false)
                            }
                        }
                        1 -> {
                            ScreenTitle("MICROPHONE", "PCL can't hear you without it.")
                            Panel(accent = if (mic) C.Green else C.Amber) {
                                Text2(if (mic) "● Microphone allowed" else "○ Microphone not allowed yet", if (mic) C.Green else C.Amber, 14, bold = true)
                                Spacer(Modifier.height(6.dp))
                                Text2("PCL listens only while its notification is showing, and only for “Chronos Lock” and your commands.", C.Soft, 13, mono = false)
                            }
                        }
                        2 -> {
                            ScreenTitle("VOICE", "How PCL hears you.")
                            Panel(accent = if (voiceReady) C.Green else if (!google) C.Red else C.Amber) {
                                Text2(if (google) "● Google speech service found" else "○ No Google speech service on this phone", if (google) C.Green else C.Red, 13, bold = true)
                                Spacer(Modifier.height(6.dp))
                                Text2(
                                    if (google) "PCL's own offline voice is optional here, but recommended: it works without internet, understands more languages, and keeps your music playing."
                                    else "PCL will use its own offline voice instead. It is about 40 MB and installs once. Use Wi-Fi.",
                                    C.Soft, 13, mono = false
                                )
                                Spacer(Modifier.height(10.dp))
                                Text2("LANGUAGES (pick one or two)", C.Dim, 10, spacing = 2)
                                Spacer(Modifier.height(6.dp))
                                VoskMic.LANGS.forEach { l ->
                                    val on = l.id in sel
                                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Chip((if (on) "✓ " else "") + l.label, on, C.Cyan) {
                                            sel = if (on && sel.size > 1) sel - l.id else if (!on) sel + l.id else sel
                                            ChronosEngine.setVoskLangs(sel)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                VoiceLangRows(compact = true)
                            }
                        }
                        3 -> {
                            ScreenTitle("DISPLAY OVER OTHER APPS", "Needed for your programs to open other apps.")
                            Panel(accent = if (overlay) C.Green else C.Amber) {
                                Text2(if (overlay) "● Allowed" else "○ Not allowed yet", if (overlay) C.Green else C.Amber, 14, bold = true)
                                Spacer(Modifier.height(6.dp))
                                Text2("Android blocks apps from opening other apps in the background. With this allowed, a program like “Mode 1 plays a song on Spotify” works even when PCL isn't on screen. Skip it and PCL will show a notification you have to tap instead.", C.Soft, 13, mono = false)
                                if (!overlay) {
                                    Spacer(Modifier.height(10.dp))
                                    Text2("Tap ALLOW, switch PCL on in the list, then come back.", C.Dim, 12, mono = false)
                                }
                            }
                        }
                        4 -> {
                            ScreenTitle("KEEP LISTENING", "Stops your phone from freezing PCL.")
                            Panel(accent = if (battery) C.Green else C.Amber) {
                                Text2(if (battery) "● Background running allowed" else "○ Not allowed yet", if (battery) C.Green else C.Amber, 14, bold = true)
                                Spacer(Modifier.height(6.dp))
                                Text2("Some phones (Vivo, Xiaomi, Oppo, Samsung) stop apps in the background and PCL stops hearing you with the screen off. Allowing this prevents it.", C.Soft, 13, mono = false)
                            }
                        }
                        else -> {
                            ScreenTitle("ALL SET", "You're ready.")
                            Panel(accent = C.Green) {
                                Text2("Say “Chronos Lock” (or just “Chronos”), then try: “what time is it”, “mode 1”, “open chatbot”.", C.Text, 14, mono = false)
                                Spacer(Modifier.height(8.dp))
                                Text2("Next: open the GUIDE to set up the A.I. chatbot, or STYLE to rename your modes.", C.Soft, 13, mono = false)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (skippable) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Chip("SKIP FOR NOW", false, C.Soft) { step++ }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step > 0) PillButton("BACK", C.Soft, modifier = Modifier.weight(1f)) { step-- }
                    val label = when {
                        step == last -> "FINISH"
                        step == 0 -> "START"
                        ready -> "NEXT"
                        step == 1 -> "ALLOW MICROPHONE"
                        step == 2 -> if (downloading) "DOWNLOADING…" else "INSTALL VOICE"
                        step == 3 -> "ALLOW"
                        else -> "ALLOW"
                    }
                    PillButton(label, C.Cyan, filled = true, modifier = Modifier.weight(if (step > 0) 2f else 1f)) {
                        when {
                            step == last -> onDone()
                            step == 0 || ready -> step++
                            step == 1 -> micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            step == 2 -> if (!downloading) sel.filter { !VoskMic.isReady(it) }.forEach { ChronosEngine.installVoice(it) }
                            step == 3 -> open(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)))
                            step == 4 -> open(ctx, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
                            else -> {}
                        }
                    }
                }
                if (step == last) {
                    Spacer(Modifier.height(8.dp))
                    PillButton("OPEN THE GUIDE", C.Green, modifier = Modifier.fillMaxWidth()) { ChronosEngine.tab.value = Screen.GUIDE; onDone() }
                }
            }
        }
    }
}
