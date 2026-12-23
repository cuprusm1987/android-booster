package com.masabed.androidbooster

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.widget.Button
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var tvMode: TextView
    private lateinit var tvRam: TextView
    private lateinit var tvStorage: TextView
    private lateinit var tvLog: TextView
    private lateinit var scrollLog: ScrollView
    private lateinit var progressBar: ProgressBar

    private var hasRoot = false
    private val logBuilder = StringBuilder()

    // Whitelist aplikasi penting yang tidak pernah dihentikan paksa
    private val whitelist = setOf(
        "com.masabed.androidbooster",
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger",
        "com.android.mms", "com.android.contacts", "com.android.incallui",
        "com.android.phone", "com.android.deskclock", "com.android.settings",
        "com.google.android.gms", "com.google.android.gsf", "com.android.vending",
        "com.miui.home", "com.miui.securitycenter", "com.coloros.safecenter",
        "com.android.launcher", "com.android.systemui"
    )

    // Daftar aplikasi latar belakang non-penting (MIUI / Realme / Facebook / Google bloat)
    private val nonEssentialBg = listOf(
        "com.miui.msa.global", "com.miui.analytics", "com.miui.daemon",
        "com.miui.videoplayer", "com.miui.player", "com.mi.globalbrowser",
        "com.android.browser", "com.xiaomi.mipicks", "com.xiaomi.midrop",
        "com.xiaomi.glgm", "com.xiaomi.gamecenter", "com.miui.yellowpage",
        "com.miui.bugreport", "com.miui.hybrid", "com.mi.android.globalminusscreen",
        "com.facebook.services", "com.facebook.system", "com.facebook.appmanager",
        "com.google.android.feedback", "com.google.android.apps.magazines",
        "com.google.android.videos", "com.google.android.music",
        "com.heytap.market", "com.heytap.browser", "com.heytap.pictorial",
        "com.coloros.gamespace", "com.coloros.video", "com.oppo.music"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMode = findViewById(R.id.tvMode)
        tvRam = findViewById(R.id.tvRam)
        tvStorage = findViewById(R.id.tvStorage)
        tvLog = findViewById(R.id.tvLog)
        scrollLog = findViewById(R.id.scrollLog)
        progressBar = findViewById(R.id.progressBar)

        findViewById<Button>(R.id.btnCache).setOnClickListener { runTask { cleanCache() } }
        findViewById<Button>(R.id.btnJunk).setOnClickListener { runTask { cleanJunkFiles() } }
        findViewById<Button>(R.id.btnBg).setOnClickListener { runTask { stopBackgroundApps() } }
        findViewById<Button>(R.id.btnAll).setOnClickListener {
            runTask {
                val ramBefore = getAvailableRamMb()
                appendLog("=== MULAI BERSIHKAN SEMUA ===")
                setProgressUi(10)
                cleanCache()
                setProgressUi(45)
                cleanJunkFiles()
                setProgressUi(75)
                stopBackgroundApps()
                val ramAfter = getAvailableRamMb()
                setProgressUi(100)
                appendLog("=== SELESAI | RAM: $ramBefore MB -> $ramAfter MB (${formatDiff(ramAfter - ramBefore)} MB) ===")
                autoCopyLog()
            }
        }
        findViewById<Button>(R.id.btnCopy).setOnClickListener {
            copyToClipboard(logBuilder.toString())
            Toast.makeText(this, "Log disalin ke clipboard!", Toast.LENGTH_SHORT).show()
        }

        updateMetrics()
        checkStoragePermission()
        thread {
            hasRoot = checkRootAccess()
            runOnUiThread {
                tvMode.text = if (hasRoot) {
                    "Mode: ROOT aktif (trim-caches + kill-all + drop_caches tersedia)"
                } else {
                    "Mode: Non-Root (bersihkan sampah /sdcard & background apps standar)"
                }
            }
            appendLog(if (hasRoot) "[BERHASIL] Akses ROOT terdeteksi." else "[INFO] Berjalan di mode Non-Root. Untuk trim cache sistem penuh, gunakan PC ADB atau root.")
        }
    }

    private fun runTask(block: () -> Unit) {
        thread {
            try {
                block()
                runOnUiThread { updateMetrics() }
            } catch (e: Exception) {
                appendLog("[GAGAL] ${e.message}")
            }
        }
    }

    private fun cleanCache() {
        appendLog("Membersihkan cache aplikasi...")
        if (hasRoot) {
            runRoot("pm trim-caches 999G")
            runRoot("sync; echo 3 > /proc/sys/vm/drop_caches")
            appendLog("[BERHASIL] Seluruh cache aplikasi di-trim (ROOT).")
        } else {
            val freed = deleteDirContents(externalCacheDir) + deleteDirContents(cacheDir)
            appendLog("[INFO] Non-root: cache lokal dibersihkan (${formatBytes(freed)}). Cache sistem app lain butuh ADB/Root.")
        }
        autoCopyLog()
    }

    private fun cleanJunkFiles() {
        appendLog("Memindai file sampah aman di penyimpanan internal...")
        val rootDir = Environment.getExternalStorageDirectory()
        var deletedFiles = 0
        var freedBytes = 0L

        val thumbDirs = listOf(
            File(rootDir, "DCIM/.thumbnails"),
            File(rootDir, "Pictures/.thumbnails"),
            File(rootDir, "Movies/.thumbnails")
        )
        for (dir in thumbDirs) {
            if (dir.exists()) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile) {
                        val len = f.length()
                        if (f.delete()) { deletedFiles++; freedBytes += len }
                    }
                }
            }
        }

        val junkExt = setOf("tmp", "temp", "log")
        fun scanSafe(dir: File, depth: Int) {
            if (depth > 4 || !dir.exists() || !dir.isDirectory) return
            val path = dir.absolutePath
            if (path.contains("/Android/data") || path.contains("/Android/obb")) return
            dir.listFiles()?.forEach { f ->
                if (f.isDirectory) {
                    scanSafe(f, depth + 1)
                    if (f.listFiles()?.isEmpty() == true) { f.delete() }
                } else if (f.isFile && junkExt.contains(f.extension.lowercase(Locale.ROOT))) {
                    val len = f.length()
                    if (f.delete()) { deletedFiles++; freedBytes += len }
                }
            }
        }
        scanSafe(rootDir, 0)

        appendLog("[BERHASIL] $deletedFiles file sampah dihapus (${formatBytes(freedBytes)}).")
        autoCopyLog()
    }

    private fun stopBackgroundApps() {
        val ramBefore = getAvailableRamMb()
        appendLog("Menghentikan proses latar belakang yang tidak dipakai...")
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        var stopped = 0

        if (hasRoot) {
            runRoot("am kill-all")
            for (pkg in nonEssentialBg) {
                if (!whitelist.contains(pkg)) {
                    val out = runRoot("pm path $pkg")
                    if (out.contains("package:")) {
                        runRoot("am force-stop $pkg")
                        runRoot("cmd appops set $pkg RUN_IN_BACKGROUND ignore")
                        runRoot("cmd appops set $pkg RUN_ANY_IN_BACKGROUND ignore")
                        stopped++
                        appendLog("  - [STOP] $pkg")
                    }
                }
            }
        } else {
            for (pkg in nonEssentialBg) {
                if (!whitelist.contains(pkg)) {
                    am.killBackgroundProcesses(pkg)
                    stopped++
                }
            }
        }

        Thread.sleep(1000)
        val ramAfter = getAvailableRamMb()
        appendLog("[BERHASIL] $stopped target diproses. RAM: $ramBefore MB -> $ramAfter MB (${formatDiff(ramAfter - ramBefore)} MB).")
        autoCopyLog()
    }

    private fun checkStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            } catch (_: Exception) {}
        }
    }

    private fun updateMetrics() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val availMb = mi.availMem / (1024 * 1024)
        val totalMb = mi.totalMem / (1024 * 1024)
        tvRam.text = "RAM Tersedia: $availMb MB / $totalMb MB"

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        val totalGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        tvStorage.text = String.format(Locale.US, "Storage Kosong: %.2f GB / %.2f GB", freeGb, totalGb)
    }

    private fun getAvailableRamMb(): Long {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.availMem / (1024 * 1024)
    }

    private fun checkRootAccess(): Boolean {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val out = BufferedReader(InputStreamReader(p.inputStream)).readText()
            p.waitFor() == 0 && out.contains("uid=0")
        } catch (_: Exception) {
            false
        }
    }

    private fun runRoot(cmd: String): String {
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            val out = BufferedReader(InputStreamReader(p.inputStream)).readText()
            p.waitFor()
            out
        } catch (_: Exception) {
            ""
        }
    }

    private fun deleteDirContents(dir: File?): Long {
        var bytes = 0L
        if (dir == null || !dir.exists()) return 0L
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) bytes += deleteDirContents(f)
            else {
                val len = f.length()
                if (f.delete()) bytes += len
            }
        }
        return bytes
    }

    private fun formatBytes(b: Long): String = when {
        b >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
        b >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", b / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.1f KB", b / 1024.0)
    }

    private fun formatDiff(mb: Long): String = if (mb >= 0) "+$mb" else "$mb"

    private fun setProgressUi(v: Int) {
        runOnUiThread { progressBar.progress = v }
    }

    private fun appendLog(msg: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val line = "[$ts] $msg\n"
        logBuilder.append(line)
        runOnUiThread {
            tvLog.text = logBuilder.toString()
            scrollLog.post { scrollLog.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun autoCopyLog() {
        runOnUiThread { copyToClipboard(logBuilder.toString()) }
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("AndroidBoosterLog", text))
    }
}
