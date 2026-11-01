package com.me.fluxbg

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Lets the user tick photos and videos already stored in the app and returns them in tick order. */
class LibraryPickerActivity : Activity() {

    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_FILES = "files"
    }

    private lateinit var ui: Ui
    private lateinit var doneBtn: TextView
    private val chosen = ArrayList<String>()
    private val badges = HashMap<String, TextView>()
    private val tiles = HashMap<String, FrameLayout>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ui = Ui(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
        val kind = intent.getStringExtra(EXTRA_KIND) ?: Kind.FUSION

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            setOnApplyWindowInsetsListener { v, ins ->
                @Suppress("DEPRECATION")
                v.setPadding(0, ins.systemWindowInsetTop, 0, ins.systemWindowInsetBottom)
                ins
            }
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(4))
        }
        head.addView(ui.label("‹  Cancel", 15f, Ui.A, true).apply {
            setPadding(0, ui.dp(8), ui.dp(16), ui.dp(8))
            setOnClickListener { finish() }
        })
        head.addView(ui.label("Add from library", 28f, Ui.TEXT, true), ui.lp(-2, -2, 2))
        head.addView(ui.label("Tap to select  ·  Items are added in the order you tap", 12f, Ui.MUTED), ui.lp(-2, -2, 4))
        root.addView(head, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(16))
        }
        scroll.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val images = if (kind != Kind.DYNAMIC) Store.images(this) else emptyList()
        val videos = if (kind != Kind.STATIC) Store.library(this) else emptyList()
        if (images.isEmpty() && videos.isEmpty()) {
            col.addView(ui.label("Nothing here yet. Add ${Kind.noun(kind)} from your gallery first.", 14f, Ui.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(0, ui.dp(60), 0, 0)
            }, ui.lp(-1, -2))
        }
        if (images.isNotEmpty()) section(col, "Images", images, kind == Kind.FUSION)
        if (videos.isNotEmpty()) section(col, "Videos", videos, kind == Kind.FUSION)

        doneBtn = ui.button("", true).apply { setOnClickListener { done() } }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(16))
        }
        bar.addView(doneBtn, ui.lp(-1, -2))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        setContentView(root)
        refreshBadges()
    }

    private fun section(col: LinearLayout, title: String, files: List<String>, showTitle: Boolean) {
        if (showTitle) col.addView(ui.label(title, 16f, Ui.TEXT, true), ui.lp(-2, -2, 14))
        val gap = ui.dp(8)
        val w = (resources.displayMetrics.widthPixels - ui.dp(40) - gap * 2) / 3
        val h = (w * 1.5f).toInt()
        var i = 0
        while (i < files.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (j in 0 until 3) {
                if (i + j >= files.size) break
                row.addView(tile(files[i + j], w, h), LinearLayout.LayoutParams(w, h).apply { if (j > 0) leftMargin = gap })
            }
            col.addView(row, ui.lp(-1, -2, if (i == 0) 10 else 8))
            i += 3
        }
    }

    private fun tile(file: String, w: Int, h: Int): FrameLayout {
        val fl = FrameLayout(this).apply {
            background = ui.rounded(Ui.CARD, 14)
            clipToOutline = true
            setOnClickListener { toggle(file) }
        }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            tag = file
        }
        fl.addView(img, FrameLayout.LayoutParams(-1, -1))
        Thumbs.load(this, file) { bmp, _ -> if (img.tag == file && bmp != null) img.setImageBitmap(bmp) }

        val badge = ui.label("", 12f, Ui.DARK, true).apply { gravity = Gravity.CENTER }
        fl.addView(badge, FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.TOP or Gravity.END).apply {
            setMargins(0, ui.dp(6), ui.dp(6), 0)
        })
        badges[file] = badge
        tiles[file] = fl
        return fl
    }

    private fun toggle(file: String) {
        if (!chosen.remove(file)) chosen.add(file)
        refreshBadges()
    }

    private fun refreshBadges() {
        for ((file, badge) in badges) {
            val idx = chosen.indexOf(file)
            val on = idx >= 0
            badge.text = if (on) "${idx + 1}" else ""
            badge.background = if (on) {
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.A, Ui.B)).apply { shape = GradientDrawable.OVAL }
            } else {
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(110, 0, 0, 0))
                    setStroke(ui.dp(2), Color.WHITE)
                }
            }
            tiles[file]?.foreground = if (on) {
                GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = ui.dp(14).toFloat()
                    setStroke(ui.dp(3), Ui.A)
                }
            } else null
        }
        doneBtn.text = if (chosen.isEmpty()) "Select photos or videos" else "Add ${chosen.size} selected"
        doneBtn.alpha = if (chosen.isEmpty()) 0.5f else 1f
    }

    private fun done() {
        if (chosen.isEmpty()) return
        setResult(RESULT_OK, Intent().putExtra(EXTRA_FILES, chosen.toTypedArray()))
        finish()
    }
}