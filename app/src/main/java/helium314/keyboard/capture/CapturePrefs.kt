// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs

/**
 * Reads the screen clip settings, clamped to the ranges the settings screen offers.
 *
 * The values are kept in the keyboard preferences, so the settings screen, the capture service
 * and the handle all see the same values.
 */
object CapturePrefs {

    const val MIN_HOLD_MS = 200
    const val MAX_HOLD_MS = 2000
    const val MIN_HANDLE_WIDTH_PX = 1
    const val MAX_HANDLE_WIDTH_PX = 30
    const val MIN_PANEL_WIDTH_PERCENT = 40
    const val MAX_PANEL_WIDTH_PERCENT = 95

    /** Sentinel for "no colour chosen", the handle is drawn in its default white. */
    const val NO_HANDLE_COLOR = 0

    fun dragHoldMs(context: Context): Int = context.prefs()
        .getInt(Settings.PREF_SCREEN_CLIP_DRAG_HOLD_MS, Defaults.PREF_SCREEN_CLIP_DRAG_HOLD_MS)
        .coerceIn(MIN_HOLD_MS, MAX_HOLD_MS)

    fun handleWidthPx(context: Context): Int = context.prefs()
        .getInt(Settings.PREF_SCREEN_CLIP_HANDLE_WIDTH_PX, Defaults.PREF_SCREEN_CLIP_HANDLE_WIDTH_PX)
        .coerceIn(MIN_HANDLE_WIDTH_PX, MAX_HANDLE_WIDTH_PX)

    fun panelWidthFraction(context: Context): Float = context.prefs()
        .getInt(Settings.PREF_SCREEN_CLIP_PANEL_WIDTH_PERCENT, Defaults.PREF_SCREEN_CLIP_PANEL_WIDTH_PERCENT)
        .coerceIn(MIN_PANEL_WIDTH_PERCENT, MAX_PANEL_WIDTH_PERCENT) / 100f

    fun handleColor(context: Context): Int = context.prefs()
        .getInt(Settings.PREF_SCREEN_CLIP_HANDLE_COLOR, Defaults.PREF_SCREEN_CLIP_HANDLE_COLOR)

    fun dragColor(context: Context): Int = context.prefs()
        .getInt(Settings.PREF_SCREEN_CLIP_DRAG_COLOR, Defaults.PREF_SCREEN_CLIP_DRAG_COLOR)
}
