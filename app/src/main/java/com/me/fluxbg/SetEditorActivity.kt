package com.me.fluxbg

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * Creates or edits a set: name, play order, the photos and videos in it, how long each photo shows
 * and how fast each video plays. Sets are saved so they can be applied and switched at any time.
 */
class SetEditorActivity : Activity() {

    companion object {
        const val EXTRA_ID = "set_id"
        const val EXTRA_KIND = "set_kind"
        private const val REQ_LIBRARY = 11
        private const val REQ_GALLERY = 12
        private const val REQ_CROP = 13
    }

    private lateinit var ui: Ui
    private lateinit var base: WallSet
    private val items = ArrayList<SetItem>()
    private var name = ""
    private var random = false
    private var dirty = false
    private var existing = false
    private var deleted = false
    private var importing = false
    private var bulkSec = Sets.DEFAULT_SEC
    private var bulkSpeed = Sets.DEFAULT_SPEED

    private lateinit var nameInput: EditText
    private lateinit var itemsBox: LinearLayout
    private lateinit var itemsTitle: TextView
    private lateinit var orderViews: List<TextView>
    private lateinit var addBtn: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ui = Ui(this)
        val id = intent.getStringExtra(EXTRA_ID)
        if (id != null) {
            val loaded = Sets.get(this, id)
            if (loaded == null) {
                finish()
                return
            }
            base = loaded
            existing = true
        } else {
            base = Sets.newSet(intent.getStringExtra(EXTRA_KIND) ?: Kind.FUSION)
        }
        name = if (existing) base.name else defaultName(base.kind)
        random = base.random
        items.addAll(base.items.filter { File(filesDir, it.file).exists() })
        items.firstOrNull { Store.isImage(it.file) }?.let { bulkSec = it.sec }
        items.firstOrNull { !Store.isImage(it.file) }?.let { bulkSpeed = it.speed }

        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
        buildUi()
        updateOrderUi()
        rebuildItems()
    }

    private fun defaultName(kind: String) = "${Kind.title(kind)} set ${Sets.all(this).count { it.kind == kind } + 1}"

    private fun fmtDur(ms: Long): String {
        val t = ms.coerceAtLeast(0L) / 1000
        return "${t / 60}:${(t % 60).toString().padStart(2, '0')}"
    }

    // ---------------------------------------------------------------- UI

    private fun buildUi() {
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
            setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(32))
        }
        root.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        col.addView(ui.label("‹  My library", 15f, Ui.A, true).apply {
            setPadding(0, ui.dp(8), ui.dp(16), ui.dp(8))
            setOnClickListener { finish() }
        }, ui.lp(-2, -2))
        col.addView(ui.label(if (existing) "Edit set" else "New set", 28f, Ui.TEXT, true), ui.lp(-2, -2, 2))
        col.addView(ui.label("${Kind.title(base.kind)} set  ·  ${Kind.noun(base.kind)}", 12f, Ui.DARK, true).apply {
            setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4))
            background = ui.gradient(10)
        }, ui.lp(-2, -2, 8))

        col.addView(ui.label("Name", 13f, Ui.MUTED, true), ui.lp(-2, -2, 18))
        nameInput = EditText(this).apply {
            setText(name)
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.MUTED)
            hint = "Set name"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            background = ui.rounded(Ui.CARD, 16)
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, bf: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    name = s?.toString() ?: ""
                    dirty = true
                }
            })
        }
        col.addView(nameInput, ui.lp(-1, -2, 8))

        col.addView(ui.label("Play order", 13f, Ui.MUTED, true), ui.lp(-2, -2, 18))
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ui.rounded(Ui.CARD, 16)
            setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
        }
        orderViews = listOf("In order", "Random").mapIndexed { i, n ->
            ui.label(n, 14f, Ui.MUTED, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(11), 0, ui.dp(11))
                setOnClickListener {
                    random = i == 1
                    dirty = true
                    updateOrderUi()
                }
            }.also { seg.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
        }
        col.addView(seg, ui.lp(-1, -2, 8))

        col.addView(ui.label("Timing for every item", 13f, Ui.MUTED, true), ui.lp(-2, -2, 18))
        val timing = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ui.rounded(Ui.CARD, 18)
            setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        }
        if (base.kind != Kind.DYNAMIC) {
            val v = ui.label(Sets.fmtSec(bulkSec), 14f, Ui.A, true)
            timing.addView(timingRow("Each photo shows for", v, {
                bulkSec = Sets.stepSec(bulkSec, -1)
                v.text = Sets.fmtSec(bulkSec)
                applyBulk()
            }, {
                bulkSec = Sets.stepSec(bulkSec, 1)
                v.text = Sets.fmtSec(bulkSec)
                applyBulk()
            }), ui.lp(-1, -2))
        }
        if (base.kind != Kind.STATIC) {
            val v = ui.label(Sets.fmtSpeed(bulkSpeed), 14f, Ui.A, true)
            timing.addView(timingRow("Every video plays at", v, {
                bulkSpeed = Sets.stepSpeed(bulkSpeed, -1)
                v.text = Sets.fmtSpeed(bulkSpeed)
                applyBulk()
            }, {
                bulkSpeed = Sets.stepSpeed(bulkSpeed, 1)
                v.text = Sets.fmtSpeed(bulkSpeed)
                applyBulk()
            }), ui.lp(-1, -2, if (base.kind == Kind.FUSION) 10 else 0))
        }
        col.addView(timing, ui.lp(-1, -2, 8))
        col.addView(ui.label("You can also set a different time or speed on each item below.", 11f, Ui.MUTED), ui.lp(-2, -2, 6))

        itemsTitle = ui.label("Items", 20f, Ui.TEXT, true)
        col.addView(itemsTitle, ui.lp(-2, -2, 24))
        col.addView(ui.label("Tap a picture to crop or trim it  ·  Use the arrows to reorder", 12f, Ui.MUTED), ui.lp(-2, -2, 4))
        itemsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(itemsBox, ui.lp(-1, -2, 12))

        addBtn = ui.button("+  Add ${Kind.noun(base.kind)}", false).apply { setOnClickListener { showAddDialog() } }
        col.addView(addBtn, ui.lp(-1, -2, 12))

        col.addView(ui.button("Save set", true).apply { setOnClickListener { onSave() } }, ui.lp(-1, -2, 22))
        col.addView(ui.button("Save and apply…", false).apply { setOnClickListener { onApply() } }, ui.lp(-1, -2, 10))
        if (existing) {
            col.addView(ui.label("Delete set", 14f, Ui.DANGER, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(14), 0, ui.dp(14))
                setOnClickListener { confirmDelete() }
            }, ui.lp(-1, -2, 6))
        }

        setContentView(root)
    }

    private fun timingRow(label: String, value: TextView, minus: () -> Unit, plus: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(ui.label(label, 14f, Ui.TEXT, true), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(stepper(value, minus, plus))
        return row
    }

    private fun stepBtn(t: String, click: () -> Unit) = ui.label(t, 18f, Ui.TEXT, true).apply {
        gravity = Gravity.CENTER
        background = ui.ripple(ui.rounded(Ui.CARD2, 12))
        setOnClickListener { click() }
    }

    private fun stepper(value: TextView, minus: () -> Unit, plus: () -> Unit): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        value.gravity = Gravity.CENTER
        box.addView(stepBtn("−", minus), LinearLayout.LayoutParams(ui.dp(40), ui.dp(36)))
        box.addView(value, LinearLayout.LayoutParams(ui.dp(70), -2))
        box.addView(stepBtn("+", plus), LinearLayout.LayoutParams(ui.dp(40), ui.dp(36)))
        return box
    }

    private fun updateOrderUi() {
        orderViews.forEachIndexed { i, v ->
            val on = (i == 1) == random
            v.setTextColor(if (on) Ui.DARK else Ui.MUTED)
            v.background = if (on) ui.gradient(12) else null
        }
    }

    // ---------------------------------------------------------------- items

    private fun applyBulk() {
        for (i in items.indices) {
            items[i] = if (Store.isImage(items[i].file)) items[i].copy(sec = bulkSec) else items[i].copy(speed = bulkSpeed)
        }
        dirty = true
        rebuildItems()
    }

    private fun rebuildItems() {
        itemsBox.removeAllViews()
        itemsTitle.text = "Items  ·  ${items.size}"
        if (items.isEmpty()) {
            itemsBox.addView(ui.label("Nothing here yet. Add ${Kind.noun(base.kind)} below.", 13f, Ui.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(ui.dp(16), ui.dp(26), ui.dp(16), ui.dp(26))
                background = ui.rounded(Ui.CARD, 18)
            }, ui.lp(-1, -2))
            return
        }
        for (i in items.indices) itemsBox.addView(itemRow(i), ui.lp(-1, -2, if (i == 0) 0 else 10))
    }

    private fun itemRow(i: Int): View {
        val item = items[i]
        val image = Store.isImage(item.file)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.rounded(Ui.CARD, 18)
            setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
        }
        val thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = ui.rounded(Ui.CARD2, 12)
            clipToOutline = true
            tag = item.file
            setOnClickListener { openCrop(item.file) }
        }
        row.addView(thumb, LinearLayout.LayoutParams(ui.dp(64), ui.dp(100)))

        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = ui.label("${i + 1}  ·  ${if (image) "Photo" else "Video"}", 14f, Ui.TEXT, true)
        mid.addView(title)
        mid.addView(ui.label(if (image) "Shows for" else "Plays at", 11f, Ui.MUTED), ui.lp(-2, -2, 8))
        val value = ui.label(if (image) Sets.fmtSec(item.sec) else Sets.fmtSpeed(item.speed), 14f, Ui.A, true)
        mid.addView(stepper(value, { change(i, -1, value) }, { change(i, 1, value) }), ui.lp(-2, -2, 3))
        row.addView(mid, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = ui.dp(12) })

        val acts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        acts.addView(actBtn("▲", i > 0) { move(i, -1) }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(34)))
        acts.addView(actBtn("✕", true) { remove(i) }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(34)).apply { topMargin = ui.dp(4) })
        acts.addView(actBtn("▼", i < items.size - 1) { move(i, 1) }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(34)).apply { topMargin = ui.dp(4) })
        row.addView(acts)

        Thumbs.load(this, item.file) { bmp, dur ->
            if (thumb.tag == item.file) {
                if (bmp != null) thumb.setImageBitmap(bmp)
                if (!image && dur > 0L) title.text = "${i + 1}  ·  Video  ·  ${fmtDur(dur)}"
            }
        }
        return row
    }

    private fun actBtn(t: String, enabled: Boolean, click: () -> Unit) = ui.label(t, 14f, Ui.TEXT, true).apply {
        gravity = Gravity.CENTER
        background = ui.ripple(ui.rounded(Ui.CARD2, 12))
        alpha = if (enabled) 1f else 0.3f
        isEnabled = enabled
        setOnClickListener { click() }
    }

    private fun change(i: Int, dir: Int, value: TextView) {
        val item = items[i]
        if (Store.isImage(item.file)) {
            val s = Sets.stepSec(item.sec, dir)
            items[i] = item.copy(sec = s)
            value.text = Sets.fmtSec(s)
        } else {
            val v = Sets.stepSpeed(item.speed, dir)
            items[i] = item.copy(speed = v)
            value.text = Sets.fmtSpeed(v)
        }
        dirty = true
    }

    private fun move(i: Int, dir: Int) {
        val j = i + dir
        if (j < 0 || j >= items.size) return
        val t = items[i]
        items[i] = items[j]
        items[j] = t
        dirty = true
        rebuildItems()
    }

    private fun remove(i: Int) {
        if (i < 0 || i >= items.size) return
        items.removeAt(i)
        dirty = true
        rebuildItems()
    }

    private fun openCrop(file: String) {
        @Suppress("DEPRECATION")
        startActivityForResult(
            Intent(this, EditorActivity::class.java)
                .putExtra(EditorActivity.EXTRA_FILE, file)
                .putExtra(EditorActivity.EXTRA_EDIT_ONLY, true),
            REQ_CROP
        )
    }

    // ---------------------------------------------------------------- adding

    private fun showAddDialog() {
        if (importing) return
        FluxDialog(this).icon("+").title("Add ${Kind.noun(base.kind)}").message("Where do you want to pick them from?")
            .option("🗂", "My library", "Things already stored in fluxbg") { pickLibrary() }
            .option("🖼", "Gallery", "Select one or more from your phone") { pickGallery() }
            .button("Cancel", FluxDialog.SECONDARY)
            .show()
    }

    private fun pickLibrary() {
        @Suppress("DEPRECATION")
        startActivityForResult(
            Intent(this, LibraryPickerActivity::class.java).putExtra(LibraryPickerActivity.EXTRA_KIND, base.kind),
            REQ_LIBRARY
        )
    }

    private fun pickGallery() {
        val i = Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        when (base.kind) {
            Kind.STATIC -> i.setType("image/*")
            Kind.DYNAMIC -> i.setType("video/*")
            else -> {
                i.setType("*/*")
                i.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
            }
        }
        @Suppress("DEPRECATION")
        startActivityForResult(i, REQ_GALLERY)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQ_LIBRARY -> addFiles(data.getStringArrayExtra(LibraryPickerActivity.EXTRA_FILES)?.toList() ?: emptyList())
            REQ_GALLERY -> {
                val uris = ArrayList<Uri>()
                val clip = data.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
                } else {
                    data.data?.let { uris.add(it) }
                }
                importUris(uris)
            }
        }
    }

    private fun addFiles(files: List<String>) {
        var added = 0
        for (f in files) {
            if (!Kind.accepts(base.kind, f) || !File(filesDir, f).exists()) continue
            items.add(SetItem(f, bulkSec, bulkSpeed))
            added++
        }
        if (added > 0) {
            dirty = true
            rebuildItems()
        }
    }

    private fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        importing = true
        addBtn.text = "Importing…"
        val kind = base.kind
        Thread {
            val names = ArrayList<String>()
            var failed = 0
            for (u in uris) {
                val hint: Boolean? = when (kind) {
                    Kind.STATIC -> true
                    Kind.DYNAMIC -> false
                    else -> Importer.isImageUri(this, u)
                }
                val n = Importer.copyAny(this, u, hint)
                if (n != null && Kind.accepts(kind, n)) names.add(n) else failed++
            }
            runOnUiThread {
                importing = false
                addBtn.text = "+  Add ${Kind.noun(kind)}"
                addFiles(names)
                if (failed > 0) {
                    FluxDialog.info(
                        this, "Some files were skipped",
                        if (failed == 1) "fluxbg couldn’t open 1 file." else "fluxbg couldn’t open $failed files."
                    )
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- saving

    private fun persist(): Boolean {
        if (deleted) return false
        if (items.isEmpty() && !existing) return false
        if (dirty || !existing) {
            val nm = name.trim().ifEmpty { defaultName(base.kind) }
            base = Sets.save(this, base.copy(name = nm, random = random, items = items.toList()))
            dirty = false
            existing = true
        }
        return true
    }

    private fun finishHome(msg: String?) {
        setResult(RESULT_OK, Intent().putExtra(EditorActivity.EXTRA_MSG, msg))
        finish()
    }

    private fun needItems(): Boolean {
        if (items.isNotEmpty()) return false
        FluxDialog.info(this, "Add something first", "A set needs at least one ${if (base.kind == Kind.DYNAMIC) "video" else if (base.kind == Kind.STATIC) "photo" else "photo or video"}.")
        return true
    }

    private fun onSave() {
        if (needItems()) return
        persist()
        finishHome("Saved ${base.name}")
    }

    private fun onApply() {
        if (needItems()) return
        persist()
        Applier.applySet(this, base) { msg -> finishHome(msg) }
    }

    private fun confirmDelete() {
        FluxDialog(this).icon("🗑").title("Delete set?")
            .message("The photos and videos stay in your library.")
            .button("Cancel", FluxDialog.SECONDARY)
            .button("Delete", FluxDialog.DANGER) {
                deleted = true
                Sets.delete(this, base.id)
                finishHome("Set deleted")
            }
            .show()
    }

    override fun onPause() {
        persist()
        super.onPause()
    }
}