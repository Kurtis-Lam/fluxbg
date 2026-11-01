package com.me.fluxbg

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

object Kind {
    const val STATIC = "static"
    const val DYNAMIC = "dynamic"
    const val FUSION = "fusion"

    fun title(kind: String) = when (kind) {
        STATIC -> "Static"
        DYNAMIC -> "Dynamic"
        else -> "Fusion"
    }

    fun noun(kind: String) = when (kind) {
        STATIC -> "photos"
        DYNAMIC -> "videos"
        else -> "photos and videos"
    }

    fun accepts(kind: String, file: String) = when (kind) {
        STATIC -> Store.isImage(file)
        DYNAMIC -> !Store.isImage(file)
        else -> true
    }
}

/** One entry of a set: a stored file, how long it shows (images) or how fast it plays (videos). */
data class SetItem(val file: String, val sec: Int, val speed: Float)

data class WallSet(
    val id: String,
    val name: String,
    val kind: String,
    val random: Boolean,
    val items: List<SetItem>,
    val created: Long,
    val rev: Long
)

/** Saved sets of photos and videos that can be applied to the home or lock screen at any time. */
object Sets {
    const val DEFAULT_SEC = 5
    const val DEFAULT_SPEED = 1f

    val SECS = intArrayOf(1, 2, 3, 5, 8, 10, 15, 20, 30, 45, 60, 120, 300, 600, 900, 1800, 3600)
    val SPEEDS = floatArrayOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

    private fun sp(c: Context) = c.getSharedPreferences("fluxbg_sets", Context.MODE_PRIVATE)

    fun stepSec(cur: Int, dir: Int): Int {
        var best = 0
        for (i in SECS.indices) if (abs(SECS[i] - cur) < abs(SECS[best] - cur)) best = i
        return SECS[(best + dir).coerceIn(0, SECS.lastIndex)]
    }

    fun stepSpeed(cur: Float, dir: Int): Float {
        var best = 0
        for (i in SPEEDS.indices) if (abs(SPEEDS[i] - cur) < abs(SPEEDS[best] - cur)) best = i
        return SPEEDS[(best + dir).coerceIn(0, SPEEDS.lastIndex)]
    }

    fun fmtSec(s: Int): String = when {
        s < 60 -> "$s s"
        s % 3600 == 0 -> "${s / 3600} h"
        s % 60 == 0 -> "${s / 60} min"
        else -> "${s / 60} min ${s % 60} s"
    }

    fun fmtSpeed(v: Float): String {
        val s = if (v == Math.floor(v.toDouble()).toFloat()) v.toInt().toString() else v.toString()
        return "$s×"
    }

    fun newSet(kind: String) =
        WallSet(UUID.randomUUID().toString().take(12), "", kind, false, emptyList(), System.currentTimeMillis(), 0L)

    private fun toJson(s: WallSet): JSONObject {
        val arr = JSONArray()
        for (item in s.items) {
            arr.put(JSONObject().put("f", item.file).put("s", item.sec).put("v", item.speed.toDouble()))
        }
        return JSONObject()
            .put("id", s.id)
            .put("name", s.name)
            .put("kind", s.kind)
            .put("random", s.random)
            .put("created", s.created)
            .put("rev", s.rev)
            .put("items", arr)
    }

    private fun fromJson(o: JSONObject): WallSet {
        val arr = o.optJSONArray("items") ?: JSONArray()
        val items = ArrayList<SetItem>()
        for (i in 0 until arr.length()) {
            val row = arr.getJSONObject(i)
            items.add(SetItem(row.getString("f"), row.optInt("s", DEFAULT_SEC), row.optDouble("v", 1.0).toFloat()))
        }
        return WallSet(
            o.getString("id"),
            o.optString("name", "Set"),
            o.optString("kind", Kind.FUSION),
            o.optBoolean("random", false),
            items,
            o.optLong("created", 0L),
            o.optLong("rev", 0L)
        )
    }

    private fun write(c: Context, list: List<WallSet>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        sp(c).edit().putString("list", arr.toString()).apply()
    }

    /** All saved sets, newest first. */
    fun all(c: Context): List<WallSet> {
        val raw = sp(c).getString("list", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }.sortedByDescending { it.created }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun get(c: Context, id: String): WallSet? = all(c).firstOrNull { it.id == id }

    fun save(c: Context, s: WallSet): WallSet {
        val stamped = s.copy(rev = System.nanoTime())
        write(c, all(c).filter { it.id != s.id } + stamped)
        return stamped
    }

    fun delete(c: Context, id: String) {
        write(c, all(c).filter { it.id != id })
        Store.clearSet(c, id)
    }

    fun containing(c: Context, file: String): Int = all(c).count { s -> s.items.any { it.file == file } }

    fun removeFile(c: Context, file: String) {
        val list = all(c)
        if (list.none { s -> s.items.any { it.file == file } }) return
        write(c, list.map { s ->
            if (s.items.any { it.file == file }) s.copy(items = s.items.filter { it.file != file }, rev = System.nanoTime()) else s
        })
    }
}