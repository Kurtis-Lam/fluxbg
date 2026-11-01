package com.me.fluxbg

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

/** Applies a saved set to the home screen, the lock screen or both. */
object Applier {

    fun applySet(act: Activity, set: WallSet, done: (String?) -> Unit) {
        if (Store.planOf(act, set) == null) {
            FluxDialog.info(act, "Nothing to play", "This set has no photos or videos yet.")
            return
        }
        FluxDialog(act).icon("▶").title("Apply ${set.name}").message("Choose where this set should play.")
            .option("📱", "Home screen", "Plays behind your icons") { run(act, set, listOf(Slot.HOME), done) }
            .option("🔒", "Lock screen", "Plays on the lock screen") { run(act, set, listOf(Slot.LOCK), done) }
            .option("✨", "Both", "Home screen and lock screen") { run(act, set, listOf(Slot.HOME, Slot.LOCK), done) }
            .button("Cancel", FluxDialog.SECONDARY)
            .show()
    }

    private fun run(act: Activity, set: WallSet, slots: List<String>, done: (String?) -> Unit) {
        slots.forEach { Store.applySet(act, it, set.id) }
        val comp = ComponentName(act, FluxWallpaperService::class.java)
        if (alreadyLive(act, slots, comp)) {
            done("Switched to ${set.name}")
            return
        }
        try {
            act.startActivity(
                Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, comp)
            )
            done(null)
        } catch (_: Exception) {
            FluxDialog(act).icon("▶").title("Choose fluxbg")
                .message("Your phone can’t open the preview directly. Pick fluxbg from the live wallpaper list on the next screen.")
                .button("Cancel", FluxDialog.SECONDARY)
                .button("Open list", FluxDialog.PRIMARY) {
                    try {
                        act.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                        done(null)
                    } catch (_: Exception) {
                        FluxDialog.info(act, "No wallpaper picker", "This device has no live wallpaper picker. Try Settings > Home screen & wallpaper.")
                    }
                }
                .show()
        }
    }

    private fun alreadyLive(c: Context, slots: List<String>, comp: ComponentName): Boolean {
        if (Build.VERSION.SDK_INT < 34 && slots == listOf(Slot.LOCK)) return false
        return try {
            val wm = WallpaperManager.getInstance(c)
            val check = if (Build.VERSION.SDK_INT < 34) listOf(Slot.HOME) else slots
            check.all { slot ->
                val info = if (Build.VERSION.SDK_INT >= 34) {
                    wm.getWallpaperInfo(if (slot == Slot.LOCK) WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_SYSTEM)
                } else {
                    wm.wallpaperInfo
                }
                info?.component == comp
            }
        } catch (_: Throwable) {
            false
        }
    }
}