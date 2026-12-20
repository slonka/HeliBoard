// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.stt

import android.content.Context
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SttUtils
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SttState {
    UNINITIALIZED,
    LOADING_MODEL,
    READY,
    RECORDING,
    TRANSCRIBING,
    ERROR
}

interface SttCallback {
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onError(error: String)
    fun onStateChanged(state: SttState)
}

object SttManager {
    private const val TAG = "SttManager"
    private const val PARTIAL_RESULT_POLL_MS = 2000L

    var state: SttState = SttState.UNINITIALIZED
        private set

    private var engineHandle: Long = 0L
    private var callback: SttCallback? = null
    private var appContext: Context? = null
    private var scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var pollingJob: Job? = null
    private var supportsStreaming = false
    private var amplitudeFailureLogged = false
    private var partialFailureLogged = false

    fun initEngine() {
        if (state == SttState.LOADING_MODEL || state == SttState.READY) return
        if (!SttUtils.isSTTAvailable()) {
            Log.w(TAG, "STT not available - library or model missing")
            return
        }

        val modelDir = SttUtils.getModelDir()
        if (modelDir == null) {
            Log.e(TAG, "STT model dir is unavailable, engine stays uninitialized")
            return
        }
        setState(SttState.LOADING_MODEL)

        scope.launch {
            try {
                val handle = SttJniBridge.initEngine(modelDir.absolutePath, "auto")
                if (handle == 0L) {
                    Log.e(TAG, "STT engine init returned no handle for model dir ${modelDir.absolutePath} " +
                        "(model files: ${modelDir.listFiles()?.joinToString { it.name }})")
                    withContext(Dispatchers.Main) { setState(SttState.ERROR) }
                    callback?.onError("Failed to initialize STT engine")
                    return@launch
                }
                engineHandle = handle
                supportsStreaming = SttJniBridge.supportsStreaming(handle)
                withContext(Dispatchers.Main) { setState(SttState.READY) }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to init STT engine", e)
                withContext(Dispatchers.Main) { setState(SttState.ERROR) }
                callback?.onError("Engine init failed: ${e.message}")
            }
        }
    }

    fun startRecording(cb: SttCallback, context: Context) {
        callback = cb
        appContext = context.applicationContext
        val liveTranscription = context.prefs().getBoolean(
            Settings.PREF_STT_LIVE_TRANSCRIPTION, Defaults.PREF_STT_LIVE_TRANSCRIPTION)
        if (state == SttState.UNINITIALIZED || state == SttState.ERROR) {
            initEngine()
        }
        if (state != SttState.READY) {
            // Queue start after init completes
            scope.launch {
                // Wait for engine to become ready (up to 30s)
                var waited = 0L
                while (state == SttState.LOADING_MODEL && waited < 30_000L) {
                    delay(100)
                    waited += 100
                }
                if (state == SttState.READY) {
                    withContext(Dispatchers.Main) { doStartRecording(liveTranscription) }
                } else {
                    Log.e(TAG, "engine not ready after waiting for init, state is $state")
                    cb.onError("Engine not ready (state: $state)")
                }
            }
            return
        }
        doStartRecording(liveTranscription)
    }

    private fun doStartRecording(liveTranscription: Boolean) {
        if (engineHandle == 0L) {
            Log.e(TAG, "no STT engine handle to start recording with, state is $state")
            callback?.onError("No engine handle")
            return
        }
        amplitudeFailureLogged = false
        partialFailureLogged = false
        setState(SttState.RECORDING)
        scope.launch {
            try {
                SttJniBridge.startRecording(engineHandle)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start recording", e)
                withContext(Dispatchers.Main) {
                    setState(SttState.ERROR)
                    callback?.onError("Recording failed: ${e.message}")
                }
                return@launch
            }
        }

        // Start polling for partial results if supported and enabled
        if (supportsStreaming && liveTranscription) {
            pollingJob = scope.launch {
                while (isActive && state == SttState.RECORDING) {
                    delay(PARTIAL_RESULT_POLL_MS)
                    try {
                        val partial = SttJniBridge.getPartialResult(engineHandle)
                        if (partial != null) {
                            withContext(Dispatchers.Main) {
                                callback?.onPartialResult(partial)
                            }
                        }
                    } catch (e: Exception) {
                        if (!partialFailureLogged) {
                            partialFailureLogged = true
                            Log.w(TAG, "could not read the partial transcription result", e)
                        }
                    }
                }
            }
        }
    }

    fun stopRecording() {
        if (state != SttState.RECORDING) return
        pollingJob?.cancel()
        pollingJob = null
        setState(SttState.TRANSCRIBING)

        scope.launch {
            try {
                val raw = SttJniBridge.stopRecording(engineHandle)
                val result = CleanupClient.cleanupIfEnabled(appContext, raw)
                withContext(Dispatchers.Main) {
                    setState(SttState.READY)
                    callback?.onFinalResult(result)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop recording", e)
                withContext(Dispatchers.Main) {
                    setState(SttState.READY)
                    callback?.onError("Transcription failed: ${e.message}")
                }
            }
        }
    }

    fun cancelRecording() {
        if (state != SttState.RECORDING && state != SttState.TRANSCRIBING) return
        pollingJob?.cancel()
        pollingJob = null

        scope.launch {
            try {
                SttJniBridge.cancelRecording(engineHandle)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to cancel recording", e)
            }
            withContext(Dispatchers.Main) { setState(SttState.READY) }
        }
    }

    fun getAmplitude(): Float {
        if (state != SttState.RECORDING || engineHandle == 0L) return 0f
        return try {
            SttJniBridge.getAudioAmplitude(engineHandle)
        } catch (e: Exception) {
            if (!amplitudeFailureLogged) {
                amplitudeFailureLogged = true
                Log.w(TAG, "could not read the audio amplitude for the waveform", e)
            }
            0f
        }
    }

    fun release() {
        pollingJob?.cancel()
        pollingJob = null
        if (engineHandle != 0L) {
            try {
                SttJniBridge.freeEngine(engineHandle)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to free engine", e)
            }
            engineHandle = 0L
        }
        callback = null
        appContext = null
        setState(SttState.UNINITIALIZED)
        scope.cancel()
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    }

    private fun setState(newState: SttState) {
        state = newState
        callback?.onStateChanged(newState)
    }
}
