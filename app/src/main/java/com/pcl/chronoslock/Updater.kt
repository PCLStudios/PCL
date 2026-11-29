package com.pcl.chronoslock

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * "A new version is out". Looks at the newest public release on GitHub. If it is newer than the installed app:
 *  - the app shows a prompt with SKIP (never ask about that version again) and UPDATE (opens the GitHub release), and
 *  - a notification is posted once per version; tapping it opens the GitHub release too.
 * Checks run when the app opens and every few hours while PCL's listening service is running. Fails silently when offline.
 */
object Updater {
    private const val API = "https://api.github.com/repos/PCLStudios/PCL/releases/latest"
    const val PAGE = "https://github.com/PCLStudios/PCL/releases/latest"
    private const val EVERY_MS = 30L * 60 * 1000          // never check more often than every 30 minutes
    private const val LOOP_MS = 6L * 60 * 60 * 1000       // background re-check while the service runs
    private const val CHANNEL = "pcl_updates"

    class Info(val version: String, val notes: String)

    var pending by mutableStateOf<Info?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var running = false
    private var looping = false

    fun installedVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" }.getOrDefault("")

    /** Called by the listening service: checks now and then every few hours, posting a notification when there is news. */
    fun startBackgroundChecks(ctx: Context) {
        if (looping) return
        looping = true
        val app = ctx.applicationContext
        val tick = object : Runnable {
            override fun run() { check(app); main.postDelayed(this, LOOP_MS) }
        }
        main.postDelayed(tick, 20_000)
    }

    fun check(ctx: Context) {
        if (running) return
        val app = ctx.applicationContext
        val prefs = app.getSharedPreferences("pcl", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("upd_last", 0L) < EVERY_MS && pending == null) return
        running = true
        Thread {
            var found: Info? = null
            try {
                val c = URL(API).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "PCL-updater")
                if (c.responseCode == 200) {
                    val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    val tag = o.optString("tag_name")
                    if (tag.isNotBlank() && !o.optBoolean("draft") && !o.optBoolean("prerelease")) found = Info(tag, clean(o.optString("body")))
                }
                c.disconnect()
            } catch (e: Exception) {
                // offline or rate-limited: try again later
            }
            main.post {
                running = false
                prefs.edit().putLong("upd_last", System.currentTimeMillis()).apply()
                val f = found
                if (f != null && isNewer(f.version, installedVersion(app)) && prefs.getString("upd_skip", "") != f.version) {
                    pending = f
                    if (prefs.getString("upd_notified", "") != f.version) {
                        prefs.edit().putString("upd_notified", f.version).apply()
                        notifyNewVersion(app, f)
                    }
                }
            }
        }.start()
    }

    private fun notifyNewVersion(ctx: Context, info: Info) {
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "PCL updates", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                ctx, 77, Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val n = android.app.Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("PCL ${info.version.removePrefix("v")} is available")
                .setContentText("Tap to download the update from GitHub")
                .setContentIntent(open).setAutoCancel(true).build()
            nm.notify(7700, n)
        }
    }

    /** SKIP: never ask about this particular version again (a newer one will ask again). */
    fun skip(ctx: Context) {
        pending?.let { ctx.applicationContext.getSharedPreferences("pcl", Context.MODE_PRIVATE).edit().putString("upd_skip", it.version).apply() }
        pending = null
    }

    /** UPDATE: opens the latest release on GitHub. */
    fun download(ctx: Context) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        pending = null
    }

    fun later() { pending = null }

    fun isNewer(latest: String, installed: String): Boolean {
        val a = nums(latest)
        val b = nums(installed)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun nums(v: String): List<Int> = v.split(Regex("[^0-9]+")).filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }

    private fun clean(body: String): String = body.replace("\r", "").lines()
        .map { it.trim().trimStart('#', '*', '-', ' ').replace("`", "").replace("**", "") }
        .filter { it.isNotBlank() }.take(6).joinToString("\n").take(400)
}

@Composable
fun UpdateDialog() {
    val info = Updater.pending ?: return
    val ctx = LocalContext.current
    Dialog(onDismissRequest = { Updater.later() }) {
        Panel(accent = C.Green) {
            Text2("UPDATE AVAILABLE", C.Green, 14, bold = true, spacing = 3)
            Spacer(Modifier.height(6.dp))
            Text2("PCL ${info.version.removePrefix("v")} is out. You have ${Updater.installedVersion(ctx)}.", C.Text, 13, mono = false)
            if (info.notes.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text2("WHAT'S NEW", C.Dim, 10, spacing = 2)
                Spacer(Modifier.height(4.dp))
                Text2(info.notes, C.Soft, 12, mono = false)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("SKIP", C.Soft, modifier = Modifier.weight(1f)) { Updater.skip(ctx) }
                PillButton("UPDATE", C.Green, filled = true, modifier = Modifier.weight(1f)) { Updater.download(ctx) }
            }
        }
    }
}
