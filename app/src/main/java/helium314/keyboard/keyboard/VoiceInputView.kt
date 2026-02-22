// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils

class VoiceInputView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : LinearLayout(context, attrs, defStyle) {

    private lateinit var transcriptionText: TextView
    private lateinit var statusText: TextView
    private lateinit var cancelButton: ImageButton
    private lateinit var stopButton: ImageButton
    private lateinit var redoButton: ImageButton
    private lateinit var transcriptionScroll: ScrollView

    var onStopClicked: (() -> Unit)? = null
    var onCancelClicked: (() -> Unit)? = null
    var onRedoClicked: (() -> Unit)? = null

    override fun onFinishInflate() {
        super.onFinishInflate()
        transcriptionText = findViewById(R.id.voice_transcription_text)
        statusText = findViewById(R.id.voice_status_text)
        cancelButton = findViewById(R.id.voice_cancel_button)
        stopButton = findViewById(R.id.voice_stop_button)
        redoButton = findViewById(R.id.voice_redo_button)
        transcriptionScroll = findViewById(R.id.voice_transcription_scroll)

        cancelButton.setOnClickListener { onCancelClicked?.invoke() }
        stopButton.setOnClickListener { onStopClicked?.invoke() }
        redoButton.setOnClickListener { onRedoClicked?.invoke() }
    }

    fun setupColors() {
        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.MAIN_BACKGROUND)
        transcriptionText.setTextColor(colors.get(ColorType.KEY_TEXT))
        statusText.setTextColor(colors.get(ColorType.KEY_HINT_TEXT))
        colors.setColor(cancelButton, ColorType.TOOL_BAR_KEY)
        colors.setColor(stopButton, ColorType.TOOL_BAR_KEY)
        colors.setColor(redoButton, ColorType.TOOL_BAR_KEY)
    }

    fun setupSize() {
        val settingsValues = Settings.getValues()
        val keyboardHeight = ResourceUtils.getKeyboardHeight(resources, settingsValues)
        layoutParams = layoutParams?.apply { height = keyboardHeight }
            ?: LayoutParams(LayoutParams.MATCH_PARENT, keyboardHeight)
    }

    fun showRecording() {
        transcriptionText.text = ""
        statusText.text = context.getString(R.string.stt_listening)
        stopButton.setImageResource(R.drawable.ic_stop)
        stopButton.visibility = View.VISIBLE
        cancelButton.visibility = View.VISIBLE
        redoButton.visibility = View.GONE
    }

    fun showTranscribing() {
        statusText.text = context.getString(R.string.stt_transcribing)
        stopButton.visibility = View.GONE
        cancelButton.visibility = View.VISIBLE
        redoButton.visibility = View.GONE
    }

    fun showResult(text: String) {
        transcriptionText.text = text
        statusText.text = ""
        stopButton.visibility = View.GONE
        cancelButton.visibility = View.VISIBLE
        redoButton.visibility = View.VISIBLE
    }

    fun showError(message: String) {
        transcriptionText.text = ""
        statusText.text = message
        stopButton.visibility = View.GONE
        cancelButton.visibility = View.VISIBLE
        redoButton.visibility = View.VISIBLE
    }

    fun updatePartialResult(text: String) {
        transcriptionText.text = text
        transcriptionScroll.post { transcriptionScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    fun reset() {
        transcriptionText.text = ""
        statusText.text = ""
    }
}
