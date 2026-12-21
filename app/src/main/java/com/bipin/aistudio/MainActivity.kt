package com.bipin.aistudio

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var projRoot: File
    private lateinit var apkDir: File

    private lateinit var sysInfoView: TextView
    private lateinit var consoleText: TextView
    private lateinit var consoleScroll: ScrollView
    private lateinit var cmdInput: EditText
    private lateinit var logoView: CyberLogoView

    private val logBuffer = ArrayList<String>(130)
    private var activeApp = ""
    private var lastErrorLog = ""
    private var lastBuiltApk: File? = null
    private var isBusy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        prefs = getSharedPreferences("bipin_studio_v75", Context.MODE_PRIVATE)
        if (prefs.getString("ai_model", "") == "gemini-2.5-pro") prefs.edit().putString("ai_model", "gemini-3.0-flash").apply()
        projRoot = File(filesDir, "projects").apply { mkdirs() }
        apkDir = File(filesDir, "apks").apply { mkdirs() }
        activeApp = prefs.getString("active_app", "") ?: ""

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(12), dp(14), dp(12), dp(10))
        }

        // Top Flagship Dashboard Card
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#06070A"))
                setStroke(dp(1), Color.parseColor("#00D8E8"))
                cornerRadius = dp(12).toFloat()
            }
        }

        // Header Row: Animated Cyber-AI Core Emblem + System Info
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        logoView = CyberLogoView(this, prefs.getInt("avatar_theme", 0)).apply {
            layoutParams = LinearLayout.LayoutParams(dp(90), dp(90))
            setOnClickListener {
                val next = (prefs.getInt("avatar_theme", 0) + 1) % 3
                prefs.edit().putInt("avatar_theme", next).apply()
                setTheme(next)
                val themeName = when (next) { 1 -> "MATRIX EMERALD"; 2 -> "CRIMSON GOLD"; else -> "CYBER CYAN" }
                log("[LOGO] Theme switched -> $themeName")
            }
        }
        header.addView(logoView)

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        infoCol.addView(TextView(this).apply {
            text = "◈ BIPIN AI STUDIO\n  FLAGSHIP v8.1 PRO"
            setTextColor(Color.parseColor("#D8A6FF"))
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
        })
        sysInfoView = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#00E5FF"))
            setPadding(0, dp(4), 0, 0)
        }
        infoCol.addView(sysInfoView)
        header.addView(infoCol)
        card.addView(header)

        // Divider
        card.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#18363E"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(10)
                bottomMargin = dp(6)
            }
        })

        // Interactive Menu Items
        card.addView(makeMenuRow("[1]", "App Update   ", "Smart Upgrade + Fix", "#FF4D8D") { handleCommand("1") })
        card.addView(makeMenuRow("[2]", "Nayi Real App", "Architect • Pro APK", "#FF4D8D") { handleCommand("2") })
        card.addView(makeMenuRow("[3]", "Project Badlo", "Switch Workspace", "#FF4D8D") { handleCommand("3") })
        card.addView(makeMenuRow("[f]", "Auto-Fix APK ", "AI Repair Build", "#FF4D8D") { handleCommand("f") })
        card.addView(makeMenuRow("[u]", "Undo Backup  ", "Restore Snapshot", "#FF4D8D") { handleCommand("u") })
        card.addView(makeMenuRow("[r]", "Rebuild Only ", "Fast Cloud Rebuild", "#FF4D8D") { handleCommand("r") })
        card.addView(makeMenuRow("[k]", "Key/Model/Avt", "Gemini • GitHub API", "#FF4D8D") { handleCommand("k") })
        card.addView(makeMenuRow("[c]", "Clean Cache  ", "Zero-Bloat Storage", "#FFD740") { handleCommand("c") })
        card.addView(makeMenuRow("[i]", "Install APK  ", "1-Tap Direct Install", "#00E676") { handleCommand("i") })

        root.addView(card)

        // Zero-Lag Live Terminal Output Console
        consoleScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply { topMargin = dp(8) }
        }
        consoleText = TextView(this).apply {
            setTextColor(Color.parseColor("#00FF9C"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        consoleScroll.addView(consoleText)
        root.addView(consoleScroll)

        // Bottom Terminal Prompt Bar
        val promptBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0A0C10"))
                setStroke(dp(1), Color.parseColor("#1D3C45"))
                cornerRadius = dp(8).toFloat()
            }
        }
        promptBar.addView(TextView(this).apply {
            text = "◈ bipin@studio:~$ "
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
        })
        cmdInput = EditText(this).apply {
            hint = "1, 2, 3, f, u, r, k, c, i..."
            setHintTextColor(Color.parseColor("#444444"))
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setBackgroundColor(Color.TRANSPARENT)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, _, _ ->
                val c = text.toString().trim()
                setText("")
                if (c.isNotEmpty()) handleCommand(c)
                true
            }
        }
        promptBar.addView(cmdInput)
        val runBtn = Button(this).apply {
            text = "RUN"
            textSize = 11f
            setTextColor(Color.BLACK)
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E5FF"))
                cornerRadius = dp(6).toFloat()
            }
            setPadding(dp(10), dp(4), dp(10), dp(4))
            minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            setOnClickListener {
                val c = cmdInput.text.toString().trim()
                cmdInput.setText("")
                if (c.isNotEmpty()) handleCommand(c)
            }
        }
        promptBar.addView(runBtn)
        root.addView(promptBar)

        setContentView(root)
        log("◈ BIPIN AI STUDIO v8.1 PRO Ready (Zero-Lag + Cloud Engine).")
        log("Tap logo to change neon theme | Tap [k] to connect Gemini & GitHub.")
        updateHeaderInfo()
    }

    private fun calcStorageText(): String {
        var bytes = 0L
        fun addDir(dir: File) {
            dir.listFiles()?.forEach { f ->
                if (f.isDirectory) addDir(f) else bytes += f.length()
            }
        }
        addDir(projRoot)
        addDir(apkDir)
        return if (bytes >= 1024 * 1024) String.format("%.1f MB", bytes / (1024f * 1024f)) else "${bytes / 1024} KB"
    }

    private fun updateHeaderInfo() {
        runOnUiThread {
            val model = prefs.getString("ai_model", "gemini-2.5-flash") ?: "gemini-2.5-flash"
            val shortModel = model.replace("gemini-", "G-")
            val hasKeys = !prefs.getString("gemini", "").isNullOrEmpty() && !prefs.getString("gh_token", "").isNullOrEmpty()
            val sysState = if (hasKeys) "● ONLINE" else "● SET KEYS [k]"
            val appLabel = if (activeApp.isEmpty()) "(none)" else activeApp
            sysInfoView.text = "SYS: $sysState\nAI : $shortModel | MEM: ${calcStorageText()}\nAPP: $appLabel\nFIX: ∞ AUTO • CLOUD"
        }
    }

    private fun handleCommand(raw: String) {
        val c = raw.lowercase().trim()
        log("◈ bipin@studio:~$ $c")
        when (c) {
            "1" -> {
                if (activeApp.isEmpty()) {
                    log("[WARN] Pehle koi project select [3] ya naya app [2] banao!")
                } else {
                    showPromptDialog("App Update: $activeApp", "Kya naya feature ya change chahiye?") { prompt ->
                        runPipeline(activeApp, prompt, "UPDATE")
                    }
                }
            }
            "2" -> showNewAppDialog()
            "3" -> showProjectSwitcher()
            "f" -> {
                if (activeApp.isEmpty()) log("[WARN] Koi active app nahi hai!")
                else runPipeline(activeApp, "Fix all compile/runtime issues. Last error: $lastErrorLog", "FIX")
            }
            "u" -> restoreBackup()
            "r" -> {
                if (activeApp.isEmpty()) log("[WARN] Koi active app nahi hai!")
                else runPipeline(activeApp, "", "REBUILD")
            }
            "k" -> showKeysDialog()
            "c" -> cleanCache()
            "i" -> installLastApk()
            "clear" -> runOnUiThread { logBuffer.clear(); consoleText.text = "◈ Console cleared." }
            else -> log("[INFO] Commands: 1, 2, 3, f, u, r, k, c, i, clear")
        }
    }

    private fun cleanCache() {
        var freed = 0L
        apkDir.listFiles()?.forEach { f ->
            freed += f.length()
            f.delete()
        }
        cacheDir.listFiles()?.forEach { f ->
            freed += f.length()
            f.deleteRecursively()
        }
        lastBuiltApk = null
        updateHeaderInfo()
        log("[CLEAN] ✓ Cache cleared (${freed / 1024} KB freed). Storage now: ${calcStorageText()}")
    }

    private fun showNewAppDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.parseColor("#0E0E0E"))
        }
        val nameEt = makeDialogInput("App Name (e.g. DarkCalc, FastNotes)")
        val promptEt = makeDialogInput("Real App details likho (Hinglish/English)...", 4)
        box.addView(nameEt)
        box.addView(space(dp(10)))
        box.addView(promptEt)

        AlertDialog.Builder(this)
            .setTitle("[2] Nayi Real App")
            .setView(box)
            .setPositiveButton("BUILD PRO APK") { _, _ ->
                val name = nameEt.text.toString().trim().replace(Regex("[^A-Za-z0-9]"), "")
                val req = promptEt.text.toString().trim()
                if (name.isEmpty() || req.isEmpty()) {
                    log("[ERROR] App Name aur details dono likho!")
                } else {
                    activeApp = name
                    prefs.edit().putString("active_app", activeApp).apply()
                    updateHeaderInfo()
                    runPipeline(name, req, "NEW")
                }
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun showPromptDialog(title: String, hint: String, onGo: (String) -> Unit) {
        val et = makeDialogInput(hint, 4)
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.parseColor("#0E0E0E"))
            addView(et)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("START") { _, _ ->
                val txt = et.text.toString().trim()
                if (txt.isEmpty()) log("[ERROR] Prompt khali hai!") else onGo(txt)
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun showProjectSwitcher() {
        val dirs = projRoot.listFiles()?.filter { it.isDirectory }?.map { it.name }?.sorted() ?: emptyList()
        if (dirs.isEmpty()) {
            log("[INFO] Abhi koi saved project nahi hai. [2] dabakar naya app banao!")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("[3] Project Badlo")
            .setItems(dirs.toTypedArray()) { _, which ->
                activeApp = dirs[which]
                prefs.edit().putString("active_app", activeApp).apply()
                updateHeaderInfo()
                log("[WORKSPACE] Switched to: $activeApp")
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun restoreBackup() {
        if (activeApp.isEmpty()) { log("[WARN] Koi active app nahi hai!"); return }
        val dir = File(projRoot, activeApp)
        val bak = File(dir, "MainActivity.kt.bak")
        val cur = File(dir, "MainActivity.kt")
        if (!bak.exists()) {
            log("[WARN] $activeApp ka koi backup snapshot nahi mila.")
            return
        }
        cur.writeText(bak.readText())
        log("[UNDO] ✓ $activeApp purane snapshot par restore ho gaya! Ab [r] dabakar rebuild karo.")
    }

    private fun showKeysDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.parseColor("#0E0E0E"))
        }
        box.addView(TextView(this).apply {
            text = "Gemini Key: aistudio.google.com/apikey\nGitHub Token (repo + workflow): github.com/settings/tokens"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 11f
            setPadding(0, 0, 0, dp(8))
        })
        val gKey = makeDialogInput("Gemini API Key (AIza...)").apply { setText(prefs.getString("gemini", "")) }
        val ghTok = makeDialogInput("GitHub Token (ghp_...)").apply { setText(prefs.getString("gh_token", "")) }
        val ghUser = makeDialogInput("GitHub Username").apply { setText(prefs.getString("gh_user", "vipin854")) }
        val modelSpinner = Spinner(this).apply {
            val models = arrayOf("gemini-3.0-flash", "gemini-2.5-flash")
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, models)
            val saved = prefs.getString("ai_model", "gemini-2.5-flash")
            setSelection(models.indexOf(saved).coerceAtLeast(0))
        }
        box.addView(gKey); box.addView(space(dp(8)))
        box.addView(ghTok); box.addView(space(dp(8)))
        box.addView(ghUser); box.addView(space(dp(8)))
        box.addView(modelSpinner)

        AlertDialog.Builder(this)
            .setTitle("[k] Connect Google AI & GitHub")
            .setView(box)
            .setPositiveButton("SAVE") { _, _ ->
                prefs.edit()
                    .putString("gemini", gKey.text.toString().trim())
                    .putString("gh_token", ghTok.text.toString().trim())
                    .putString("gh_user", ghUser.text.toString().trim().ifEmpty { "vipin854" })
                    .putString("ai_model", modelSpinner.selectedItem.toString())
                    .apply()
                updateHeaderInfo()
                log("[SYSTEM] ✓ Google AI & GitHub connected! Status: ONLINE")
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun runPipeline(appName: String, prompt: String, mode: String) {
        if (isBusy) { log("[WARN] Ek build already chal raha hai..."); return }
        val gKey = prefs.getString("gemini", "") ?: ""
        val ghToken = prefs.getString("gh_token", "") ?: ""
        val ghUser = prefs.getString("gh_user", "vipin854") ?: "vipin854"
        val model = prefs.getString("ai_model", "gemini-2.5-flash") ?: "gemini-2.5-flash"

        if (ghToken.isEmpty() || (mode != "REBUILD" && gKey.isEmpty())) {
            log("[ERROR] Pehle [k] dabakar Gemini Key aur GitHub Token save karo!")
            return
        }

        isBusy = true
        thread {
            try {
                val pDir = File(projRoot, appName).apply { mkdirs() }
                val codeFile = File(pDir, "MainActivity.kt")
                val iconFile = File(pDir, "ic_launcher_custom.xml")

                var code = if (codeFile.exists()) codeFile.readText() else ""
                var iconXml = if (iconFile.exists()) iconFile.readText() else ""

                if (mode != "REBUILD") {
                    if (code.isNotEmpty()) File(pDir, "MainActivity.kt.bak").writeText(code)
                    log("[1/4] AI ($model) real app code likh raha hai ($mode)...")
                    val prevCode = code
                    code = callGeminiCode(gKey, model, appName, prompt, if (mode == "NEW") "" else prevCode)
                    if (!code.contains("class MainActivity") || code.length < 400) {
                        log("[RETRY] Adhura code mila (${code.length} chars), full code mang raha hoon...")
                        code = callGeminiCode(gKey, model, appName, "$prompt\nCRITICAL: Return FULL complete Kotlin file.", if (mode == "NEW") "" else prevCode)
                    }
                    if (!code.contains("class MainActivity") || code.length < 400) {
                        throw RuntimeException("AI ne adhura code diya (${code.length} chars). Purana code safe hai!")
                    }
                    codeFile.writeText(code)
                    log("[1/4] ✓ Real code ready (${code.length} chars)!")

                    if (mode == "NEW" || iconXml.isEmpty()) {
                        log("[2/4] AI is app ke liye alag Next-Level Logo bana raha hai...")
                        iconXml = callGeminiLogo(gKey, model, appName, prompt)
                        iconFile.writeText(iconXml)
                        log("[2/4] ✓ Custom unique logo ready!")
                    }
                } else {
                    if (code.isEmpty()) { log("[ERROR] Local code nahi mila."); isBusy = false; return@thread }
                    if (iconXml.isEmpty()) iconXml = fallbackIconXml(appName)
                }

                val pkg = "com.bipin.${appName.lowercase()}"
                val pkgPath = "app/src/main/java/com/bipin/${appName.lowercase()}"
                val repo = "AIApp_$appName"

                log("[3/4] GitHub cloud repo sync: $ghUser/$repo ...")
                try {
                    ghRequest("https://api.github.com/user/repos", ghToken, "POST", JSONObject().put("name", repo).put("private", false).toString())
                } catch (_: Exception) {}

                val files = linkedMapOf(
                    "settings.gradle" to "pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }\ndependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }\nrootProject.name = \"$appName\"\ninclude \":app\"\n",
                    "build.gradle" to "plugins { id 'com.android.application' version '8.3.2' apply false; id 'org.jetbrains.kotlin.android' version '1.9.24' apply false }\n",
                    "gradle.properties" to "android.useAndroidX=true\norg.gradle.jvmargs=-Xmx2048m\n",
                    "app/build.gradle" to "plugins { id 'com.android.application'; id 'org.jetbrains.kotlin.android' }\nandroid {\n namespace '$pkg'\n compileSdk 34\n defaultConfig { applicationId \"$pkg\"; minSdk 24; targetSdk 34; versionCode 1; versionName \"1.0\" }\n compileOptions { sourceCompatibility JavaVersion.VERSION_17; targetCompatibility JavaVersion.VERSION_17 }\n kotlinOptions { jvmTarget = '17' }\n}\ndependencies {}\n",
                    "app/src/main/res/drawable/ic_launcher_custom.xml" to iconXml,
                    "app/src/main/AndroidManifest.xml" to "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n<uses-permission android:name=\"android.permission.INTERNET\"/>\n<application android:label=\"$appName\" android:icon=\"@drawable/ic_launcher_custom\" android:roundIcon=\"@drawable/ic_launcher_custom\" android:usesCleartextTraffic=\"true\" android:theme=\"@android:style/Theme.Material.NoActionBar\">\n<activity android:name=\".MainActivity\" android:exported=\"true\">\n<intent-filter><action android:name=\"android.intent.action.MAIN\"/><category android:name=\"android.intent.category.LAUNCHER\"/></intent-filter>\n</activity></application></manifest>\n",
                    "$pkgPath/MainActivity.kt" to code,
                    ".github/workflows/build.yml" to "name: Build\non: [push]\njobs:\n  build:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v4\n      - uses: actions/setup-java@v4\n        with: { distribution: 'temurin', java-version: '17' }\n      - uses: gradle/actions/setup-gradle@v4\n        with: { gradle-version: '8.7' }\n      - run: gradle assembleDebug --no-daemon\n      - uses: actions/upload-artifact@v4\n        with: { name: ${appName}_APK, path: app/build/outputs/apk/debug/app-debug.apk }\n"
                )

                for ((path, content) in files) ghPutFile(ghUser, repo, path, content, ghToken)
                log("[3/4] Cloud APK compile shuru ho gaya...")
                Thread.sleep(6000)

                var ok = false
                var lastRunId = 0L
                for (i in 1..45) {
                    val runs = JSONObject(ghRequest("https://api.github.com/repos/$ghUser/$repo/actions/runs?per_page=1", ghToken, "GET", null)).optJSONArray("workflow_runs")
                    if (runs != null && runs.length() > 0) {
                        val r = runs.getJSONObject(0); lastRunId = r.optLong("id", 0L)
                        val st = r.optString("status")
                        val conc = r.optString("conclusion")
                        log("  > Build #$i:$st ${if (conc.isNotEmpty() && conc != "null") "($conc)" else ""}")
                        if (st == "completed") { ok = (conc == "success"); break }
                    }
                    Thread.sleep(5000)
                }

                if (!ok) {
                    lastErrorLog = if (lastRunId > 0L) fetchBuildError(ghUser, repo, lastRunId, ghToken) else "Gradle compile failed."
                    log("[BUILD ERR]\n${lastErrorLog.take(360)}")
                    log("[FAIL] Build fail hua! [f] dabao — AI apne-aap repair karke build kar dega.")
                    isBusy = false
                    return@thread
                }

                log("[4/4] Build SUCCESS! APK download ho raha hai...")
                val arts = JSONObject(ghRequest("https://api.github.com/repos/$ghUser/$repo/actions/artifacts", ghToken, "GET", null)).getJSONArray("artifacts")
                val conn = URL(arts.getJSONObject(0).getString("archive_download_url")).openConnection() as HttpURLConnection
                conn.setRequestProperty("Authorization", "token $ghToken")
                conn.setRequestProperty("User-Agent", "BipinAIStudio")
                conn.connectTimeout = 20000
                conn.readTimeout = 45000
                val zis = ZipInputStream(conn.inputStream)
                var apkBytes: ByteArray? = null
                while (true) {
                    val e = zis.nextEntry ?: break
                    if (e.name.endsWith(".apk")) { apkBytes = zis.readBytes(); break }
                }
                zis.close()

                if (apkBytes != null) {
                    // Auto-clean purani temp APKs so phone storage stays ultra-light
                    apkDir.listFiles()?.forEach { it.delete() }
                    saveFileToDownloads("$appName.apk", apkBytes)
                    val localApk = File(apkDir, "$appName.apk").apply { writeBytes(apkBytes) }
                    lastBuiltApk = localApk
                    updateHeaderInfo()
                    log("[DONE] ✓ $appName.apk READY (${localApk.length() / 1024} KB)!\nSaved to Downloads/$appName.apk — Direct Installer khul raha hai...")
                    runOnUiThread { installLastApk() }
                }
            } catch (e: Exception) {
                lastErrorLog = e.message ?: "Unknown error"
                log("[ERROR] ${e.message}")
            } finally {
                isBusy = false
                updateHeaderInfo()
            }
        }
    }

    private fun installLastApk() {
        val f = lastBuiltApk ?: apkDir.listFiles()?.maxByOrNull { it.lastModified() }
        if (f == null || !f.exists()) {
            log("[INFO] Abhi koi built APK ready nahi hai.")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            log("[SYSTEM] 'Install Unknown Apps' ON karo, phir [i] dabao!")
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        val uri = Uri.parse("content://com.bipin.aistudio.apkprovider/${f.name}")
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    private fun fetchBuildError(user: String, repo: String, runId: Long, token: String): String {
        return try {
            val base = "https" + "://api.github.com/repos/$user/$repo/actions"
            val jobs = JSONObject(ghRequest("$base/runs/$runId/jobs", token, "GET", null)).optJSONArray("jobs")
            if (jobs == null || jobs.length() == 0) return "Gradle build failed."
            val jobId = jobs.getJSONObject(0).getLong("id")
            val c1 = URL("$base/jobs/$jobId/logs").openConnection() as HttpURLConnection
            c1.instanceFollowRedirects = false
            c1.setRequestProperty("Authorization", "token $token")
            c1.setRequestProperty("User-Agent", "BipinAIStudio")
            val loc = c1.getHeaderField("Location")
            val raw = if (c1.responseCode in 300..399 && !loc.isNullOrEmpty()) {
                (URL(loc).openConnection() as HttpURLConnection).inputStream.bufferedReader().readText()
            } else c1.inputStream.bufferedReader().readText()
            val errs = raw.lines().filter { it.contains("e: file://") || it.contains("error:", true) || it.contains("Unresolved reference") }.takeLast(10)
            if (errs.isEmpty()) "Gradle build failed. Fix all Kotlin syntax/imports." else errs.joinToString("\n")
        } catch (_: Exception) { "Gradle build failed. Fix Kotlin syntax/imports." }
    }

    private fun callGeminiCode(key: String, model: String, appName: String, prompt: String, existing: String): String {
        val pkg = "com.bipin.${appName.lowercase()}"
        val sys = """
            You are a principal Android engineer. Build a 100% REAL, fully working, Play Store-grade Kotlin Android app — NEVER a fake demo, NEVER placeholder buttons, NEVER dummy data.
            Rules:
            - Package MUST be: package $pkg
            - Class MUST be: class MainActivity : Activity()
            - Use ONLY standard Android SDK views and APIs (ZERO AndroidX, ZERO Material library, ZERO external dependencies).
            - Pure AMOLED black (#000000) flagship UI with crisp rounded cards, neon accents, real working logic, SharedPreferences persistence, and a subtle footer 'Crafted by Bipin Kumar'.
            - Return the COMPLETE, FULL compilable Kotlin file from package to final brace. NEVER return snippets or short text. No markdown fences.
        """.trimIndent()
        val user = "App Name: $appName\nRequirements:$prompt" + if (existing.isNotEmpty()) "\n\nExisting Code to upgrade/fix:\n$existing" else ""
        return stripFences(callGeminiRaw(key, model, "$sys\n\n$user"))
    }

    private fun callGeminiLogo(key: String, model: String, appName: String, prompt: String): String {
        return try {
            val q = """
                Design a unique, flagship, next-level Android VectorDrawable app icon XML for an app named "$appName" ($prompt).
                Rules:
                - Root tag MUST be <vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
                - Pure black (#000000) or deep obsidian background path filling 0,0 to 108,108.
                - Multi-layered geometric emblem unique to this app's purpose using vibrant neon accents (cyan, emerald, violet, gold, or crimson).
                - NO gradients (use solid hex colors only so it compiles cleanly on all SDKs), NO text elements, ONLY <path> tags.
                - Return ONLY raw XML starting with <vector and ending with </vector>.
            """.trimIndent()
            val xml = stripFences(callGeminiRaw(key, model, q))
            if (xml.startsWith("<vector") && xml.contains("</vector>") && xml.contains("viewportWidth") && !xml.contains("gradient")) xml else fallbackIconXml(appName)
        } catch (_: Exception) {
            fallbackIconXml(appName)
        }
    }

    private fun fallbackIconXml(appName: String): String {
        val accents = arrayOf("#00E5FF", "#00E676", "#BB86FC", "#FF4081", "#FFD740")
        val c1 = accents[Math.abs(appName.hashCode()) % accents.size]
        val c2 = accents[(Math.abs(appName.hashCode()) + 2) % accents.size]
        return "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\" android:width=\"108dp\" android:height=\"108dp\" android:viewportWidth=\"108\" android:viewportHeight=\"108\">\n" +
            "<path android:fillColor=\"#000000\" android:pathData=\"M0,0h108v108h-108z\"/>\n" +
            "<path android:fillColor=\"#121212\" android:pathData=\"M54,12 L90,33 L90,75 L54,96 L18,75 L18,33 Z\"/>\n" +
            "<path android:fillColor=\"$c1\" android:pathData=\"M54,22 L80,37 L54,52 L28,37 Z\"/>\n" +
            "<path android:fillColor=\"$c2\" android:pathData=\"M28,44 L51,57 L51,84 L28,71 Z\"/>\n" +
            "<path android:fillColor=\"$c1\" android:pathData=\"M80,44 L80,71 L57,84 L57,57 Z\"/>\n" +
            "</vector>"
    }

    private fun callGeminiRaw(key: String, model: String, text: String): String {
        val body = JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
        ).toString()
        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.connectTimeout = 30000
        conn.readTimeout = 90000
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toByteArray()) }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val resp = stream?.bufferedReader()?.readText() ?: ""
        if (conn.responseCode !in 200..299) throw RuntimeException("Gemini HTTP ${conn.responseCode}:${resp.take(180)}")
        return JSONObject(resp).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
    }

    private fun stripFences(raw: String): String {
        var t = raw.trim()
        if (t.startsWith("```")) t = t.substringAfter("\n")
        if (t.endsWith("```")) t = t.substringBeforeLast("```")
        return t.trim()
    }

    private fun saveFileToDownloads(fileName: String, bytes: ByteArray) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)?.let {
                contentResolver.openOutputStream(it)?.use { os -> os.write(bytes) }
            }
        } else {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), fileName).writeBytes(bytes)
        }
    }

    private fun ghPutFile(user: String, repo: String, path: String, content: String, token: String) {
        val url = "https://api.github.com/repos/$user/$repo/contents/$path"
        var sha: String? = null
        try { sha = JSONObject(ghRequest(url, token, "GET", null)).optString("sha", null) } catch (_: Exception) {}
        val json = JSONObject().put("message", "Update $path").put("content", Base64.encodeToString(content.toByteArray(), Base64.NO_WRAP))
        if (!sha.isNullOrEmpty()) json.put("sha", sha)
        ghRequest(url, token, "PUT", json.toString())
    }

    private fun ghRequest(url: String, token: String, method: String, body: String?): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.setRequestProperty("Authorization", "token $token")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "BipinAIStudio")
        if (body != null) {
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray()) }
        }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val txt = stream?.bufferedReader()?.readText() ?: ""
        if (conn.responseCode !in 200..299) throw RuntimeException("GitHub HTTP ${conn.responseCode}: ${txt.take(160)}")
        return txt
    }

    private fun makeMenuRow(key: String, title: String, sub: String, keyColor: String, click: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(TextView(this@MainActivity).apply {
                text = "$key "
                setTextColor(Color.parseColor(keyColor))
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setTypeface(typeface, Typeface.BOLD)
            })
            addView(TextView(this@MainActivity).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
            })
            addView(TextView(this@MainActivity).apply {
                text = "  $sub"
                setTextColor(Color.parseColor("#8899A6"))
                textSize = 11f
                typeface = Typeface.MONOSPACE
            })
            setOnClickListener { click() }
        }
    }

    private fun makeDialogInput(hintTxt: String, lines: Int = 1) = EditText(this).apply {
        hint = hintTxt
        setHintTextColor(Color.parseColor("#666666"))
        setTextColor(Color.WHITE)
        textSize = 13f
        maxLines = lines
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#161616"))
            setStroke(dp(1), Color.parseColor("#2E2E2E"))
            cornerRadius = dp(6).toFloat()
        }
    }

    private fun log(msg: String) = runOnUiThread {
        for (line in msg.split("\n")) {
            logBuffer.add(line)
            if (logBuffer.size > 120) logBuffer.removeAt(0)
        }
        consoleText.text = logBuffer.joinToString("\n")
        consoleScroll.post { consoleScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun space(px: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(px, px) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

class CyberLogoView(context: Context, private var themeIdx: Int) : View(context) {
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shieldFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shieldStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    private val outerArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4.5f; strokeCap = Paint.Cap.ROUND }
    private val innerArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.5f; strokeCap = Paint.Cap.ROUND }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val centerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }

    private val hexPath = Path()
    private val starPath = Path()
    private val outerRect = RectF()
    private val innerRect = RectF()

    private var angle = 0f
    private var cx = 0f
    private var cy = 0f
    private var radius = 0f

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 8000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            angle = it.animatedValue as Float
            invalidate()
        }
    }

    fun setTheme(idx: Int) {
        themeIdx = idx
        rebuildGeometryAndShaders()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isStarted) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGeometryAndShaders()
    }

    private fun rebuildGeometryAndShaders() {
        if (width <= 0 || height <= 0) return
        cx = width / 2f
        cy = height / 2f
        radius = minOf(width, height) / 2f - 4f

        val c1 = when (themeIdx) { 1 -> Color.parseColor("#00E676"); 2 -> Color.parseColor("#FF2E63"); else -> Color.parseColor("#00F0FF") }
        val c2 = when (themeIdx) { 1 -> Color.parseColor("#00B0FF"); 2 -> Color.parseColor("#FFD740"); else -> Color.parseColor("#A855F7") }
        val glow = when (themeIdx) { 1 -> Color.parseColor("#5500E676"); 2 -> Color.parseColor("#55FF2E63"); else -> Color.parseColor("#5500E5FF") }

        glowPaint.shader = RadialGradient(cx, cy, radius, intArrayOf(glow, Color.TRANSPARENT), floatArrayOf(0.2f, 1f), Shader.TileMode.CLAMP)
        shieldFillPaint.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius, Color.parseColor("#181C26"), Color.parseColor("#07080C"), Shader.TileMode.CLAMP)
        shieldStrokePaint.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius, c1, c2, Shader.TileMode.CLAMP)
        outerArcPaint.color = c1
        innerArcPaint.color = c2
        corePaint.shader = LinearGradient(cx - radius * 0.4f, cy - radius * 0.4f, cx + radius * 0.4f, cy + radius * 0.4f, c1, c2, Shader.TileMode.CLAMP)

        hexPath.reset()
        val hexR = radius * 0.80f
        for (i in 0..5) {
            val rad = Math.toRadians((60 * i - 30).toDouble())
            val x = cx + (hexR * cos(rad)).toFloat()
            val y = cy + (hexR * sin(rad)).toFloat()
            if (i == 0) hexPath.moveTo(x, y) else hexPath.lineTo(x, y)
        }
        hexPath.close()

        starPath.reset()
        val sOut = radius * 0.42f
        val sIn = radius * 0.14f
        for (i in 0..7) {
            val rad = Math.toRadians((45 * i - 90).toDouble())
            val rr = if (i % 2 == 0) sOut else sIn
            val x = cx + (rr * cos(rad)).toFloat()
            val y = cy + (rr * sin(rad)).toFloat()
            if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
        }
        starPath.close()

        val or = radius * 0.92f
        val ir = radius * 0.60f
        outerRect.set(cx - or, cy - or, cx + or, cy + or)
        innerRect.set(cx - ir, cy - ir, cx + ir, cy + ir)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (radius <= 0f) return
        canvas.drawCircle(cx, cy, radius, glowPaint)
        canvas.drawPath(hexPath, shieldFillPaint)
        canvas.drawPath(hexPath, shieldStrokePaint)

        canvas.drawArc(outerRect, angle, 75f, false, outerArcPaint)
        canvas.drawArc(outerRect, angle + 180f, 75f, false, outerArcPaint)
        canvas.drawArc(innerRect, -angle * 1.4f, 110f, false, innerArcPaint)
        canvas.drawArc(innerRect, -angle * 1.4f + 180f, 110f, false, innerArcPaint)

        canvas.drawPath(starPath, corePaint)
        canvas.drawCircle(cx, cy, radius * 0.08f, centerDotPaint)
    }
}
