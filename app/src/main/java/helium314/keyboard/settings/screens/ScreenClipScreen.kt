// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.capture.CapturePrefs
import helium314.keyboard.capture.CaptureService
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsContainer
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.dialogs.ColorPickerDialog
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.SliderPreference

@Composable
fun ScreenClipSettingsScreen(
    onClickBack: () -> Unit,
) {
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
    val items = listOf(
        SettingsWithoutKey.SCREEN_CLIP_SERVICE,
        Settings.PREF_SCREEN_CLIP_DRAG_HOLD_MS,
        Settings.PREF_SCREEN_CLIP_HANDLE_WIDTH_PX,
        Settings.PREF_SCREEN_CLIP_HANDLE_COLOR,
        Settings.PREF_SCREEN_CLIP_DRAG_COLOR,
        Settings.PREF_SCREEN_CLIP_PANEL_WIDTH_PERCENT,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_screen_clip),
        settings = items
    )
}

fun createScreenClipSettings(context: Context) = listOf(
    Setting(context, SettingsWithoutKey.SCREEN_CLIP_SERVICE,
        R.string.screen_clip_service_title, R.string.screen_clip_service_description)
    {
        ServicePreference(it)
    },
    Setting(context, Settings.PREF_SCREEN_CLIP_DRAG_HOLD_MS, R.string.screen_clip_hold_title) {
        SliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_SCREEN_CLIP_DRAG_HOLD_MS,
            range = CapturePrefs.MIN_HOLD_MS.toFloat()..CapturePrefs.MAX_HOLD_MS.toFloat(),
            stepSize = 50,
            description = { value ->
                stringResource(R.string.screen_clip_hold_value, value / 1000f)
            }
        )
    },
    Setting(context, Settings.PREF_SCREEN_CLIP_HANDLE_WIDTH_PX, R.string.screen_clip_handle_width_title) {
        SliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_SCREEN_CLIP_HANDLE_WIDTH_PX,
            range = CapturePrefs.MIN_HANDLE_WIDTH_PX.toFloat()..CapturePrefs.MAX_HANDLE_WIDTH_PX.toFloat(),
            description = { value -> stringResource(R.string.screen_clip_unit_px, value) }
        )
    },
    Setting(context, Settings.PREF_SCREEN_CLIP_HANDLE_COLOR, R.string.screen_clip_handle_color_title) {
        ColorPreference(it, Defaults.PREF_SCREEN_CLIP_HANDLE_COLOR, hasDefault = true)
    },
    Setting(context, Settings.PREF_SCREEN_CLIP_DRAG_COLOR, R.string.screen_clip_drag_color_title) {
        ColorPreference(it, Defaults.PREF_SCREEN_CLIP_DRAG_COLOR, hasDefault = true)
    },
    Setting(context, Settings.PREF_SCREEN_CLIP_PANEL_WIDTH_PERCENT, R.string.screen_clip_panel_width_title) {
        SliderPreference(
            name = it.title,
            key = it.key,
            default = Defaults.PREF_SCREEN_CLIP_PANEL_WIDTH_PERCENT,
            range = CapturePrefs.MIN_PANEL_WIDTH_PERCENT.toFloat()..CapturePrefs.MAX_PANEL_WIDTH_PERCENT.toFloat(),
            description = { value ->
                stringResource(R.string.screen_clip_unit_percent, value)
            }
        )
    },
)

@Composable
private fun ServicePreference(setting: Setting) {
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val enabled = remember(lifecycleState, setting.key) { CaptureService.isEnabled(context) }
    Preference(
        name = setting.title,
        description = stringResource(
            if (enabled) R.string.screen_clip_service_enabled else R.string.screen_clip_service_disabled
        ),
        onClick = { context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)) }
    ) { NextScreenIcon() }
}

@Composable
private fun ColorPreference(setting: Setting, defaultColor: Int, hasDefault: Boolean) {
    val prefs = LocalContext.current.prefs()
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val value = prefs.getInt(setting.key, defaultColor)
    val shown = if (value == CapturePrefs.NO_HANDLE_COLOR) 0xEEFFFFFF.toInt() else value
    Preference(name = setting.title, onClick = { showDialog = true }) {
        Box(
            Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(shown))
        )
    }
    if (showDialog)
        ColorPickerDialog(
            onDismissRequest = { showDialog = false },
            initialColor = shown,
            title = setting.title,
            showDefault = hasDefault,
            onDefault = {
                prefs.edit { remove(setting.key) }
                showDialog = false
            },
            onConfirmed = {
                prefs.edit { putInt(setting.key, it) }
                showDialog = false
            }
        )
}

@Preview
@Composable
private fun Preview() {
    SettingsActivity.settingsContainer = SettingsContainer(LocalContext.current)
    initPreview(LocalContext.current)
    Theme(previewDark) {
        Surface {
            ScreenClipSettingsScreen { }
        }
    }
}
