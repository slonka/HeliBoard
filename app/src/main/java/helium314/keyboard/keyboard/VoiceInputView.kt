// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.stt.SttManager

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
    private lateinit var waveformView: WaveformView

    private val handler = Handler(Looper.getMainLooper())
    private var polling = false
    private var silenceMs = 0L
    private var silenceTimeoutMs = 0L

    companion object {
        private const val POLL_INTERVAL_MS = 50L
        private const val SILENCE_THRESHOLD = 0.05f
    }

    private val pollAmplitude = object : Runnable {
        override fun run() {
            if (!polling) return
            val amp = SttManager.getAmplitude()
            waveformView.addAmplitude(amp)
            if (silenceTimeoutMs > 0) {
                if (amp < SILENCE_THRESHOLD) {
                    silenceMs += POLL_INTERVAL_MS
                    if (silenceMs >= silenceTimeoutMs) {
                        onStopClicked?.invoke()
                        return
                    }
                } else {
                    silenceMs = 0L
                }
            }
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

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
        waveformView = findViewById(R.id.voice_waveform)

        cancelButton.setOnClickListener { onCancelClicked?.invoke() }
        stopButton.setOnClickListener { onStopClicked?.invoke() }
        redoButton.setOnClickListener { onRedoClicked?.invoke() }
    }

    fun setupColors() {
        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.MAIN_BACKGROUND)
        transcriptionText.setTextColor(colors.get(ColorType.KEY_TEXT))
        statusText.setTextColor(colors.get(ColorType.KEY_HINT_TEXT))
        listOf(cancelButton, stopButton, redoButton).forEach {
            if (it.drawable != null) colors.setColor(it, ColorType.TOOL_BAR_KEY)
        }
        waveformView.setBarColor(colors.get(ColorType.KEY_HINT_TEXT))
    }

    fun setupSize() {
        val settingsValues = Settings.getValues()
        val keyboardHeight = ResourceUtils.getKeyboardHeight(resources, settingsValues)
        layoutParams = layoutParams?.apply { height = keyboardHeight }
            ?: LayoutParams(LayoutParams.MATCH_PARENT, keyboardHeight)
        // On Android 15+ the IME is drawn behind the navigation bar, so keep the
        // bottom content (waveform) above it instead of under the system buttons.
        val navBarBottom = ViewCompat.getRootWindowInsets(this)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        setPadding(0, 0, 0, navBarBottom)
    }

    fun showRecording() {
        transcriptionText.text = ""
        statusText.text = context.getString(R.string.stt_listening)
        stopButton.setImageResource(R.drawable.ic_stop)
        stopButton.visibility = View.VISIBLE
        cancelButton.visibility = View.VISIBLE
        redoButton.visibility = View.GONE
        waveformView.clear()
        waveformView.visibility = View.VISIBLE
        startAmplitudePolling()
    }

    fun showTranscribing() {
        stopAmplitudePolling()
        statusText.text = context.getString(R.string.stt_transcribing)
        stopButton.visibility = View.GONE
        cancelButton.visibility = View.VISIBLE
        redoButton.visibility = View.GONE
    }

    fun showResult(text: String) {
        stopAmplitudePolling()
        transcriptionText.text = text
        statusText.text = ""
        stopButton.visibility = View.GONE
        cancelButton.visibility = View.VISIBLE
        redoButton.visibility = View.VISIBLE
        waveformView.visibility = View.GONE
    }

    fun showError(message: String) {
        stopAmplitudePolling()
        transcriptionText.text = ""
        statusText.text = message
        stopButton.visibility = View.GONE
        cancelButton.visibility = View.VISIBLE
        redoButton.visibility = View.VISIBLE
        waveformView.visibility = View.GONE
    }

    fun updatePartialResult(text: String) {
        transcriptionText.text = text
        transcriptionScroll.post { transcriptionScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    fun reset() {
        stopAmplitudePolling()
        transcriptionText.text = ""
        statusText.text = ""
        waveformView.clear()
    }

    private fun startAmplitudePolling() {
        polling = true
        silenceMs = 0L
        val timeoutSec = context.prefs().getInt(
            Settings.PREF_STT_SILENCE_TIMEOUT, Defaults.PREF_STT_SILENCE_TIMEOUT)
        silenceTimeoutMs = timeoutSec * 1000L
        handler.post(pollAmplitude)
    }

    private fun stopAmplitudePolling() {
        polling = false
        handler.removeCallbacks(pollAmplitude)
    }

    override fun onDetachedFromWindow() {
        val wasPolling = polling
        super.onDetachedFromWindow()
        stopAmplitudePolling()
        if (wasPolling) onCancelClicked?.invoke()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val navBarBottom = ViewCompat.getRootWindowInsets(this)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        setPadding(0, 0, 0, navBarBottom)
    }
}
