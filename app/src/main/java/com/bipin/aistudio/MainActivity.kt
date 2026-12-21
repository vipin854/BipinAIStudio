package com.bipin.aistudio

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
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var projRoot: File
    private lateinit var apkDir: File

    private lateinit var sysInfoView: TextView
    private lateinit var consoleText: TextView
    private lateinit var consoleScroll: ScrollView
    private lateinit var cmdInput: EditText
    private lateinit var avatarView: PixelAvatarView

    private var activeApp = ""
    private var lastErrorLog = ""
    private var lastBuiltApk: File? = null
    private var isBusy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        prefs = getSharedPreferences("bipin_studio_v75", Context.MODE_PRIVATE)
        projRoot = File(filesDir, "projects").apply { mkdirs() }
        apkDir = File(filesDir, "apks").apply { mkdirs() }
        activeApp = prefs.getString("active_app", "") ?: ""

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(12), dp(14), dp(12), dp(10))
        }

        // Top Terminal Dashboard Card
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#050505"))
                setStroke(dp(1), Color.parseColor("#00C8D7"))
                cornerRadius = dp(8).toFloat()
            }
        }

        // Header Row: Pixel Avatar + System Info
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        avatarView = PixelAvatarView(this, prefs.getInt("avatar_theme", 0)).apply {
            layoutParams = LinearLayout.LayoutParams(dp(86), dp(86))
            setOnClickListener {
                val next = (prefs.getInt("avatar_theme", 0) + 1) % 3
                prefs.edit().putInt("avatar_theme", next).apply()
                setTheme(next)
                log("[AVATAR] Theme switched (#${next + 1})")
            }
        }
        header.addView(avatarView)

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        infoCol.addView(TextView(this).apply {
            text = "◈ BIPIN AI STUDIO\n  NEXT-LEVEL v7.5 PRO"
            setTextColor(Color.parseColor("#D8A6FF"))
            textSize = 12.5f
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
            setBackgroundColor(Color.parseColor("#1E3A40"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(8)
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
        card.addView(makeMenuRow("[k]", "Key/Model/Avt", "API • Pro • Avatar", "#FF4D8D") { handleCommand("k") })
        card.addView(makeMenuRow("[i]", "Install APK  ", "1-Tap Direct Install", "#00E676") { handleCommand("i") })

        root.addView(card)

        // Live Terminal Output Console
        consoleScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply { topMargin = dp(8) }
        }
        consoleText = TextView(this).apply {
            text = "◈ BIPIN AI STUDIO v7.5 PRO Ready.\nTap any menu option above ya neeche command type karo (1/2/3/f/u/r/k/i)."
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
                setColor(Color.parseColor("#0B0B0B"))
                setStroke(dp(1), Color.parseColor("#1D353B"))
                cornerRadius = dp(6).toFloat()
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
            hint = "1, 2, 3, f, u, r, k, i..."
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
                cornerRadius = dp(5).toFloat()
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
        updateHeaderInfo()
    }

    private fun updateHeaderInfo() {
        runOnUiThread {
            val model = prefs.getString("ai_model", "gemini-2.5-flash") ?: "gemini-2.5-flash"
            val shortModel = model.replace("gemini-", "G-")
            val hasKeys = !prefs.getString("gemini", "").isNullOrEmpty() && !prefs.getString("gh_token", "").isNullOrEmpty()
            val sysState = if (hasKeys) "● ONLINE" else "● SET KEYS [k]"
            val appLabel = if (activeApp.isEmpty()) "(none)" else activeApp
            sysInfoView.text = "SYS: $sysState\nAI :$shortModel\nAPP: $appLabel\nFIX: ∞ AUTO • NATIVE" } }      private fun handleCommand(raw: String) { val c = raw.lowercase().trim() log("\n◈ bipin@studio:~$ $c")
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
            "i" -> installLastApk()
            "clear" -> runOnUiThread { consoleText.text = "◈ Console cleared." }
            else -> log("[INFO] Valid commands: 1, 2, 3, f, u, r, k, i, clear")
        }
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
        log("[UNDO] ✓ $activeApp purane snapshot par restore ho gaya! Ab [r] dabakar rebuild kar sakte ho.")
    }

    private fun showKeysDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.parseColor("#0E0E0E"))
        }
        val gKey = makeDialogInput("Gemini API Key").apply { setText(prefs.getString("gemini", "")) }
        val ghTok = makeDialogInput("GitHub Token (ghp_...)").apply { setText(prefs.getString("gh_token", "")) }
        val ghUser = makeDialogInput("GitHub Username").apply { setText(prefs.getString("gh_user", "vipin854")) }
        val modelSpinner = Spinner(this).apply {
            val models = arrayOf("gemini-2.5-flash", "gemini-2.5-pro")
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, models)
            val saved = prefs.getString("ai_model", "gemini-2.5-flash")
            setSelection(if (saved == "gemini-2.5-pro") 1 else 0)
        }
        box.addView(gKey); box.addView(space(dp(8)))
        box.addView(ghTok); box.addView(space(dp(8)))
        box.addView(ghUser); box.addView(space(dp(8)))
        box.addView(modelSpinner)

        AlertDialog.Builder(this)
            .setTitle("[k] Keys & AI Model")
            .setView(box)
            .setPositiveButton("SAVE") { _, _ ->
                prefs.edit()
                    .putString("gemini", gKey.text.toString().trim())
                    .putString("gh_token", ghTok.text.toString().trim())
                    .putString("gh_user", ghUser.text.toString().trim().ifEmpty { "vipin854" })
                    .putString("ai_model", modelSpinner.selectedItem.toString())
                    .apply()
                updateHeaderInfo()
                log("[SYSTEM] ✓ Keys & Model saved!")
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
                    code = callGeminiCode(gKey, model, appName, prompt, if (mode == "NEW") "" else code)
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
                for (i in 1..45) {
                    val runs = JSONObject(ghRequest("https://api.github.com/repos/$ghUser/$repo/actions/runs?per_page=1", ghToken, "GET", null)).optJSONArray("workflow_runs")
                    if (runs != null && runs.length() > 0) {
                        val r = runs.getJSONObject(0)
                        val st = r.optString("status")
                        val conc = r.optString("conclusion")
                        log("  > Build #$i:$st ${if (conc.isNotEmpty() && conc != "null") "($conc)" else ""}")
                        if (st == "completed") { ok = (conc == "success"); break }
                    }
                    Thread.sleep(5000)
                }

                if (!ok) {
                    lastErrorLog = "Gradle compile failed for $appName ($pkg). Fix Kotlin syntax, missing imports, or Android SDK calls."
                    log("[FAIL] Build fail hua! [f] dabao — AI apne-aap repair karke build kar dega.")
                    isBusy = false
                    return@thread
                }

                log("[4/4] Build SUCCESS! APK download ho raha hai...")
                val arts = JSONObject(ghRequest("https://api.github.com/repos/$ghUser/$repo/actions/artifacts", ghToken, "GET", null)).getJSONArray("artifacts")
                val conn = URL(arts.getJSONObject(0).getString("archive_download_url")).openConnection() as HttpURLConnection
                conn.setRequestProperty("Authorization", "token $ghToken")
                conn.setRequestProperty("User-Agent", "BipinAIStudio")
                val zis = ZipInputStream(conn.inputStream)
                var apkBytes: ByteArray? = null
                while (true) {
                    val e = zis.nextEntry ?: break
                    if (e.name.endsWith(".apk")) { apkBytes = zis.readBytes(); break }
                }
                zis.close()

                if (apkBytes != null) {
                    saveFileToDownloads("$appName.apk", apkBytes)
                    val localApk = File(apkDir, "$appName.apk").apply { writeBytes(apkBytes) }
                    lastBuiltApk = localApk
                    log("[DONE] ✓ $appName.apk READY (${localApk.length() / 1024} KB)!\nSaved to Downloads/$appName.apk — Direct Installer khul raha hai...")
                    runOnUiThread { installLastApk() }
                }
            } catch (e: Exception) {
                lastErrorLog = e.message ?: "Unknown error"
                log("[ERROR] ${e.message}")
            } finally {
                isBusy = false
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

    private fun callGeminiCode(key: String, model: String, appName: String, prompt: String, existing: String): String {
        val pkg = "com.bipin.${appName.lowercase()}"
        val sys = """
            You are a principal Android engineer. Build a 100% REAL, fully working, Play Store-grade Kotlin Android app — NEVER a fake demo, NEVER placeholder buttons, NEVER dummy data.
            Rules:
            - Package MUST be: package $pkg
            - Class MUST be: class MainActivity : Activity()
            - Use ONLY standard Android SDK views and APIs (ZERO AndroidX, ZERO Material library, ZERO external dependencies).
            - Pure AMOLED black (#000000) flagship UI with crisp rounded cards, neon accents, real working logic, SharedPreferences persistence, and a subtle footer 'Crafted by Bipin Kumar'.
            - Return ONLY raw compilable Kotlin code. No markdown fences, no explanations.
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
        val url = "[https://api.github.com/repos/$user/$repo/contents/$path](https://api.github.com/repos/$user/$repo/contents/$path)"
        var sha: String? = null
        try { sha = JSONObject(ghRequest(url, token, "GET", null)).optString("sha", null) } catch (_: Exception) {}
        val json = JSONObject().put("message", "Update $path").put("content", Base64.encodeToString(content.toByteArray(), Base64.NO_WRAP))
        if (!sha.isNullOrEmpty()) json.put("sha", sha)
        ghRequest(url, token, "PUT", json.toString())
    }

    private fun ghRequest(url: String, token: String, method: String, body: String?): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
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
        consoleText.append("\n$msg")
        consoleScroll.post { consoleScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun space(px: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(px, px) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

class PixelAvatarView(context: Context, private var themeIdx: Int) : View(context) {
    private val paint = Paint()
    fun setTheme(idx: Int) { themeIdx = idx; invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cell = width / 8f
        val hood = when (themeIdx) { 1 -> "#00BFA5"; 2 -> "#FF4081"; else -> "#9C4DFF" }
        val eyes = when (themeIdx) { 1 -> "#FFD740"; 2 -> "#00E5FF"; else -> "#00F5FF" }
        val grid = arrayOf(
            "00111100",
            "01222210",
            "01233210",
            "01344310",
            "01333310",
            "01233210",
            "00122100",
            "01144110"
        )
        for (r in 0..7) {
            for (c in 0..7) {
                paint.color = when (grid[r][c]) {
                    '1' -> Color.parseColor("#2A2A35")
                    '2' -> Color.parseColor(hood)
                    '3' -> Color.parseColor("#0D0D14")
                    '4' -> Color.parseColor(eyes)
                    else -> Color.BLACK
                }
                canvas.drawRect(c * cell, r * cell, (c + 1) * cell, (r + 1) * cell, paint)
            }
        }
    }
}
