package com.me.fluxbg

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * Home screen: "My library" with three tabs. Sets are saved groups of photos and videos that can
 * be applied and switched at any time; Images and Videos hold the single wallpapers.
 */
class MainActivity : Activity() {

    private val reqPickVideo = 1
    private val reqPickImage = 2
    private val reqEdit = 3
    private val reqSet = 4

    private lateinit var ui: Ui
    private lateinit var addBtn: TextView
    private lateinit var hint: TextView
    private lateinit var grid: LinearLayout
    private lateinit var tabViews: List<TextView>
    private var importing = false
    private var tab = 1 // 0 = sets, 1 = images, 2 = videos
    private var tabChosen = false
    private var updateDialog: AlertDialog? = null

    companion object {
        private var pendingUpdate: Updater.Release? = null
        private var checkingUpdate = false
        private var downloadingUpdate = false
        private var lastUpToDateCheckMs = 0L
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ui = Ui(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG

        val root = ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            isFillViewport = true
            setOnApplyWindowInsetsListener { v, ins ->
                @Suppress("DEPRECATION")
                v.setPadding(0, ins.systemWindowInsetTop, 0, ins.systemWindowInsetBottom)
                ins
            }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(32))
        }
        root.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val title = ui.label("", 34f, Ui.TEXT, true)
        title.text = SpannableString("fluxbg").apply {
            setSpan(ForegroundColorSpan(Ui.A), 0, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(Ui.B), 4, 6, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        col.addView(title)
        col.addView(ui.label("Static and dynamic wallpapers for Huawei", 14f, Ui.MUTED), ui.lp(-2, -2, 2))

        addBtn = ui.button("+  Add wallpaper", true).apply { setOnClickListener { showAddDialog() } }
        col.addView(addBtn, ui.lp(-1, -2, 20))

        col.addView(ui.label("My library", 20f, Ui.TEXT, true), ui.lp(-2, -2, 26))

        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ui.rounded(Ui.CARD, 16)
            setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
        }
        tabViews = listOf("Sets", "Images", "Videos").mapIndexed { i, n ->
            ui.label(n, 13f, Ui.MUTED, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(11), 0, ui.dp(11))
                setOnClickListener {
                    tab = i
                    tabChosen = true
                    refresh()
                }
            }.also { seg.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
        }
        col.addView(seg, ui.lp(-1, -2, 12))

        hint = ui.label("", 12f, Ui.MUTED)
        col.addView(hint, ui.lp(-2, -2, 10))

        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(grid, ui.lp(-1, -2, 12))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(4), ui.dp(18), ui.dp(4), 0)
        }
        footer.addView(
            ui.label("fluxbg v${appVersion()}", 12f, Ui.MUTED),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        footer.addView(
            ui.label("Check for updates", 12f, Ui.A, true).apply {
                setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6))
                background = ui.ripple(ui.rounded(Ui.CARD, 10))
                setOnClickListener { checkForUpdate(true) }
            }
        )
        col.addView(footer, ui.lp(-1, -2, 8))

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (!tabChosen) {
            tab = when {
                Sets.all(this).isNotEmpty() -> 0
                Store.images(this).isNotEmpty() -> 1
                Store.library(this).isNotEmpty() -> 2
                else -> 1
            }
            tabChosen = true
        }
        refresh()
        val cached = pendingUpdate
        if (cached != null && Updater.isUpdateRequired(appVersion(), cached.version)) {
            showForcedUpdateDialog(cached)
        } else {
            pendingUpdate = null
            checkForUpdate(false)
        }
    }

    override fun onDestroy() {
        updateDialog?.takeIf { it.isShowing }?.dismiss()
        updateDialog = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- library

    private fun refresh() {
        grid.removeAllViews()
        val sets = Sets.all(this)
        val images = Store.images(this)
        val videos = Store.library(this)

        val counts = listOf(sets.size, images.size, videos.size)
        val names = listOf("Sets", "Images", "Videos")
        tabViews.forEachIndexed { i, v ->
            val on = i == tab
            v.text = "${names[i]}  ·  ${counts[i]}"
            v.setTextColor(if (on) Ui.DARK else Ui.MUTED)
            v.background = if (on) ui.gradient(12) else null
        }
        hint.text = if (tab == 0) {
            "Tap to edit  ·  Apply to switch anytime  ·  Hold to delete"
        } else {
            "Tap one to edit and apply it  ·  Hold to delete"
        }
        hint.visibility = if (counts[tab] == 0) View.GONE else View.VISIBLE

        if (counts[tab] == 0) {
            grid.addView(emptyCard(), ui.lp(-1, ui.dp(200)))
            return
        }

        if (tab == 0) {
            sets.forEachIndexed { i, s -> grid.addView(setCard(s), ui.lp(-1, -2, if (i == 0) 0 else 12)) }
            return
        }

        val files = if (tab == 1) images else videos
        val dm = resources.displayMetrics
        val gap = ui.dp(12)
        val w = (dm.widthPixels - ui.dp(40) - gap) / 2
        val ratio = (dm.heightPixels.toFloat() / dm.widthPixels).coerceIn(1.3f, 2.1f)
        val h = (w * ratio).toInt()

        var i = 0
        while (i < files.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(card(files[i], w, h), LinearLayout.LayoutParams(w, h))
            if (i + 1 < files.size) {
                row.addView(card(files[i + 1], w, h), LinearLayout.LayoutParams(w, h).apply { leftMargin = gap })
            }
            grid.addView(row, ui.lp(-1, -2, if (i == 0) 0 else 12))
            i += 2
        }
    }

    private fun emptyCard(): View {
        val head: String
        val sub: String
        val action: () -> Unit
        when (tab) {
            0 -> {
                head = "Create your first set"
                sub = "Group photos and videos into a playlist,\nthen switch between sets anytime"
                action = { showNewSetDialog() }
            }
            1 -> {
                head = "Add your first image"
                sub = "Upload a photo from your gallery,\nthen crop it and set it"
                action = { pickImage() }
            }
            else -> {
                head = "Add your first video"
                sub = "Pick a clip from your gallery,\nthen crop and trim it"
                action = { pickVideo() }
            }
        }
        val empty = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = ui.ripple(GradientDrawable().apply {
                setColor(Ui.CARD)
                cornerRadius = ui.dp(20).toFloat()
                setStroke(ui.dp(2), Color.parseColor("#2C3646"), ui.dp(8).toFloat(), ui.dp(6).toFloat())
            })
            setOnClickListener { action() }
        }
        empty.addView(ui.label("+", 44f, Ui.A, true).apply { gravity = Gravity.CENTER })
        empty.addView(ui.label(head, 18f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
        empty.addView(ui.label(sub, 13f, Ui.MUTED).apply {
            gravity = Gravity.CENTER; setPadding(0, ui.dp(6), 0, 0)
        })
        return empty
    }

    private fun setCard(s: WallSet): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12))
            background = ui.ripple(ui.rounded(Ui.CARD, 18))
            setOnClickListener { openSet(s.id, null) }
            setOnLongClickListener { confirmDeleteSet(s); true }
        }

        val first = s.items.firstOrNull { File(filesDir, it.file).exists() }?.file
        val thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = ui.rounded(Ui.CARD2, 14)
            clipToOutline = true
            tag = first
        }
        row.addView(thumb, LinearLayout.LayoutParams(ui.dp(64), ui.dp(88)))
        if (first != null) {
            Thumbs.load(this, first) { bmp, _ ->
                if (thumb.tag == first && bmp != null) thumb.setImageBitmap(bmp)
            }
        }

        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(ui.label(s.name, 16f, Ui.TEXT, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val count = if (s.items.size == 1) "1 item" else "${s.items.size} items"
        val order = if (s.random) "Random" else "In order"
        mid.addView(ui.label("${Kind.title(s.kind)}  ·  $count  ·  $order", 12f, Ui.MUTED), ui.lp(-2, -2, 3))
        val used = Store.slotsUsingSet(this, s.id)
        if (used.isNotEmpty()) {
            val names = used.joinToString(" · ") { if (it == Slot.HOME) "HOME" else "LOCK" }
            mid.addView(ui.label("Playing on $names", 11f, Ui.A, true), ui.lp(-2, -2, 6))
        }
        row.addView(mid, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = ui.dp(14) })

        val apply = ui.label("Apply", 14f, Ui.DARK, true).apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(10))
            background = ui.ripple(ui.gradient(14))
            setOnClickListener {
                Applier.applySet(this@MainActivity, s) { msg ->
                    if (msg != null) ui.snack(this@MainActivity, msg)
                    refresh()
                }
            }
        }
        row.addView(apply, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = ui.dp(10) })
        return row
    }

    private fun card(file: String, w: Int, h: Int): View {
        val fl = FrameLayout(this).apply {
            background = ui.rounded(Ui.CARD, 16)
            clipToOutline = true
            setOnClickListener { openEditor(file) }
            setOnLongClickListener { confirmDelete(file); true }
        }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            tag = file
        }
        fl.addView(img, FrameLayout.LayoutParams(-1, -1))

        val used = Store.slotsUsing(this, file)
        if (used.isNotEmpty()) {
            val names = used.joinToString(" · ") { if (it == Slot.HOME) "HOME" else "LOCK" }
            val badge = ui.label(names, 10f, Ui.DARK, true).apply {
                setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3))
                background = ui.gradient(8)
            }
            fl.addView(badge, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
                setMargins(ui.dp(8), ui.dp(8), 0, 0)
            })
        }

        val chip = ui.label("", 11f, Ui.TEXT, true).apply {
            setPadding(ui.dp(7), ui.dp(3), ui.dp(7), ui.dp(3))
            background = ui.rounded(Color.argb(170, 0, 0, 0), 8)
            visibility = View.GONE
        }
        fl.addView(chip, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, ui.dp(8), ui.dp(8))
        })

        Thumbs.load(this, file) { bmp, dur ->
            if (img.tag == file) {
                if (bmp != null) img.setImageBitmap(bmp)
                if (dur > 0L) {
                    chip.text = fmt(dur)
                    chip.visibility = View.VISIBLE
                }
            }
        }
        return fl
    }

    private fun fmt(ms: Long): String {
        val t = ms.coerceAtLeast(0L) / 1000
        return "${t / 60}:${(t % 60).toString().padStart(2, '0')}"
    }

    private fun openEditor(file: String) {
        tab = if (Store.isImage(file)) 1 else 2
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_FILE, file), reqEdit)
    }

    private fun openSet(id: String?, kind: String?) {
        tab = 0
        val i = Intent(this, SetEditorActivity::class.java)
        if (id != null) i.putExtra(SetEditorActivity.EXTRA_ID, id)
        if (kind != null) i.putExtra(SetEditorActivity.EXTRA_KIND, kind)
        @Suppress("DEPRECATION")
        startActivityForResult(i, reqSet)
    }

    private fun confirmDelete(file: String) {
        val image = Store.isImage(file)
        val kind = if (image) "image" else "video"
        val used = Store.slotsUsing(this, file)
        var msg = if (used.isEmpty()) "This removes the $kind from the app."
        else "This $kind is set as your ${used.joinToString(" and ") { if (it == Slot.HOME) "home screen" else "lock screen" }} " +
            "wallpaper. Deleting it removes it from the app; the wallpaper your phone is showing stays until you change it."
        val inSets = Sets.containing(this, file)
        if (inSets > 0) msg += "\n\nIt will also be removed from ${if (inSets == 1) "1 set" else "$inSets sets"}."
        FluxDialog(this).icon("🗑").title("Delete $kind?").message(msg)
            .button("Cancel", FluxDialog.SECONDARY)
            .button("Delete", FluxDialog.DANGER) {
                Thumbs.forget(file)
                Store.delete(this, file)
                refresh()
            }
            .show()
    }

    private fun confirmDeleteSet(s: WallSet) {
        val used = Store.slotsUsingSet(this, s.id)
        val msg = if (used.isEmpty()) "The photos and videos stay in your library."
        else "This set is playing on your ${used.joinToString(" and ") { if (it == Slot.HOME) "home screen" else "lock screen" }}. " +
            "The photos and videos stay in your library, but the wallpaper stops changing."
        FluxDialog(this).icon("🗑").title("Delete set?").message(msg)
            .button("Cancel", FluxDialog.SECONDARY)
            .button("Delete", FluxDialog.DANGER) {
                Sets.delete(this, s.id)
                refresh()
            }
            .show()
    }

    // ---------------------------------------------------------------- add / import

    private fun showAddDialog() {
        if (importing) return
        FluxDialog(this).icon("+").title("Add wallpaper").message("What kind of wallpaper do you want to add?")
            .option("🖼", "Static", "Upload an image from your gallery") { pickImage() }
            .option("🎬", "Dynamic", "Pick a video to play as a live wallpaper") { pickVideo() }
            .option("🗂", "Set", "Group photos and videos into a playlist") { showNewSetDialog() }
            .button("Cancel", FluxDialog.SECONDARY)
            .show()
    }

    private fun showNewSetDialog() {
        FluxDialog(this).icon("🗂").title("New set").message("Choose what the set can hold.")
            .option("🖼", "Static set", "Photos only, shown one after another") { openSet(null, Kind.STATIC) }
            .option("🎬", "Dynamic set", "Videos only, played one after another") { openSet(null, Kind.DYNAMIC) }
            .option("✨", "Fusion set", "Photos and videos mixed together") { openSet(null, Kind.FUSION) }
            .button("Cancel", FluxDialog.SECONDARY)
            .show()
    }

    private fun pickVideo() {
        if (importing) return
        val i = Intent(Intent.ACTION_GET_CONTENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE)
        @Suppress("DEPRECATION")
        startActivityForResult(i, reqPickVideo)
    }

    private fun pickImage() {
        if (importing) return
        val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        @Suppress("DEPRECATION")
        startActivityForResult(i, reqPickImage)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqEdit || requestCode == reqSet) {
            val msg = data?.getStringExtra(EditorActivity.EXTRA_MSG)
            if (resultCode == RESULT_OK && msg != null) ui.snack(this, msg)
            return
        }
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        if (requestCode == reqPickVideo) importFile(uri, false)
        if (requestCode == reqPickImage) importFile(uri, true)
    }

    private fun importFile(uri: Uri, image: Boolean) {
        importing = true
        addBtn.text = if (image) "Importing image…" else "Importing video…"
        Thread {
            val name = Importer.copyIn(this, uri, image)
            runOnUiThread {
                importing = false
                addBtn.text = "+  Add wallpaper"
                if (name != null) {
                    openEditor(name)
                } else {
                    FluxDialog.info(
                        this, "Couldn’t read that file",
                        if (image) "fluxbg couldn’t open that image. Try a JPG or PNG." else "fluxbg couldn’t open that video. Try an MP4."
                    )
                }
            }
        }.start()
    }

    // --------------------------------------------------------- auto-updates

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0.0"
    } catch (_: Exception) {
        "0.0.0"
    }

    private fun checkForUpdate(manual: Boolean) {
        if (checkingUpdate || downloadingUpdate) return
        if (!manual && System.currentTimeMillis() - lastUpToDateCheckMs < 30_000L) return
        checkingUpdate = true
        if (manual) ui.snack(this, "Checking GitHub releases…")
        Thread {
            var release: Updater.Release? = null
            var error: String? = null
            try {
                release = Updater.fetchLatest()
            } catch (e: Exception) {
                error = e.message
            }
            runOnUiThread {
                checkingUpdate = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                val found = release
                if (error != null || found == null) {
                    if (manual) ui.snack(this, "Could not check for updates: ${error ?: "unknown error"}")
                    return@runOnUiThread
                }
                if (Updater.isUpdateRequired(appVersion(), found.version)) {
                    pendingUpdate = found
                    showForcedUpdateDialog(found)
                } else {
                    pendingUpdate = null
                    lastUpToDateCheckMs = System.currentTimeMillis()
                    if (manual) ui.snack(this, "You're on the latest version (v${appVersion()})")
                }
            }
        }.start()
    }

    private fun showForcedUpdateDialog(release: Updater.Release) {
        if (isFinishing || isDestroyed) return
        if (updateDialog?.isShowing == true) return

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.CARD)
            setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(18))
        }
        box.addView(ui.label("Update required", 18f, Ui.TEXT, true))
        val sizeStr = Updater.formatBytes(release.sizeBytes)
        val verLine = "v${appVersion()} → v${release.version}" + if (sizeStr.isNotEmpty()) "  ·  $sizeStr" else ""
        box.addView(ui.label(verLine, 13f, Ui.A, true), ui.lp(-2, -2, 4))
        box.addView(
            ui.label("A newer version of fluxbg is available on GitHub Releases. Please update to continue.", 13f, Ui.MUTED),
            ui.lp(-1, -2, 10)
        )

        if (release.notes.isNotEmpty()) {
            val scroll = ScrollView(this).apply { background = ui.rounded(Ui.BG, 12) }
            scroll.addView(ui.label(release.notes, 12f, Ui.MUTED).apply {
                setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
            })
            box.addView(scroll, ui.lp(-1, ui.dp(120), 12))
        }

        val status = ui.label("", 12f, Ui.MUTED).apply { visibility = View.GONE }
        box.addView(status, ui.lp(-1, -2, 10))

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(Ui.A)
            progressBackgroundTintList = ColorStateList.valueOf(Ui.CARD2)
            visibility = View.GONE
        }
        box.addView(progress, ui.lp(-1, -2, 6))

        val hasApk = release.apkUrl.isNotEmpty()
        val updateBtn = ui.button(if (hasApk) "Update now" else "Open GitHub Release", true)
        box.addView(updateBtn, ui.lp(-1, -2, 14))

        val browserBtn = ui.button("Open in browser", false).apply {
            visibility = if (hasApk) View.GONE else View.VISIBLE
            setOnClickListener { openUrl(release.pageUrl) }
        }
        if (hasApk) box.addView(browserBtn, ui.lp(-1, -2, 8))

        updateBtn.setOnClickListener {
            if (!hasApk) {
                openUrl(release.pageUrl)
                return@setOnClickListener
            }
            if (downloadingUpdate) return@setOnClickListener
            if (!packageManager.canRequestPackageInstalls()) {
                status.visibility = View.VISIBLE
                status.setTextColor(Ui.A)
                status.text = "Allow \"Install unknown apps\" for fluxbg, then tap Update now again."
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    openUrl(release.pageUrl)
                }
                return@setOnClickListener
            }
            downloadingUpdate = true
            updateBtn.isEnabled = false
            updateBtn.text = "Downloading…"
            status.visibility = View.VISIBLE
            status.setTextColor(Ui.MUTED)
            status.text = "Starting download…"
            progress.visibility = View.VISIBLE
            progress.isIndeterminate = release.sizeBytes <= 0
            progress.progress = 0
            val dest = File(ApkFileProvider.updatesDir(this), "fluxbg-v${release.version}.apk")
            Thread {
                try {
                    Updater.downloadApk(release.apkUrl, dest) { pct, done, total ->
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            if (pct >= 0) {
                                progress.isIndeterminate = false
                                progress.progress = pct
                                status.text = "Downloading $pct% (${Updater.formatBytes(done)} / ${Updater.formatBytes(total)})"
                            } else {
                                progress.isIndeterminate = true
                                status.text = "Downloading ${Updater.formatBytes(done)}…"
                            }
                        }
                    }
                    runOnUiThread {
                        downloadingUpdate = false
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        updateBtn.isEnabled = true
                        updateBtn.text = "Install update"
                        progress.isIndeterminate = false
                        progress.progress = 100
                        status.setTextColor(Ui.A)
                        status.text = "Download complete. Opening installer…"
                        installApk(dest)
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        downloadingUpdate = false
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        updateBtn.isEnabled = true
                        updateBtn.text = "Retry update"
                        progress.visibility = View.GONE
                        status.setTextColor(Ui.DANGER)
                        status.text = "Download failed: ${e.message}"
                        browserBtn.visibility = View.VISIBLE
                    }
                }
            }.start()
        }

        val dialog = AlertDialog.Builder(this)
            .setView(box)
            .setCancelable(false)
            .create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnKeyListener { _, keyCode, _ -> keyCode == KeyEvent.KEYCODE_BACK }
        updateDialog = dialog
        dialog.show()
    }

    private fun installApk(apk: File) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(ApkFileProvider.uriFor(apk), "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            ui.snack(this, "Could not start installer: ${e.message}")
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            ui.snack(this, "Could not open browser: ${e.message}")
        }
    }
}