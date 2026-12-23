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

    @Volatile
    var state: SttState = SttState.UNINITIALIZED
        private set

    @Volatile
    private var engineHandle: Long = 0L
    private var callback: SttCallback? = null
    private var appContext: Context? = null
    private var scope = CoroutineScope(Dispatchers.IO.limitedParallelism(1) + SupervisorJob())
    @Volatile
    private var generation = 0
    @Volatile
    private var startQueued = false
    private var pollingJob: Job? = null
    @Volatile
    private var supportsStreaming = false
    private var amplitudeFailureLogged = false
    private var partialFailureLogged = false
    @Volatile
    private var lastError: String? = null

    fun initEngine() {
        if (state == SttState.LOADING_MODEL || state == SttState.READY) return
        if (!SttUtils.isSTTAvailable()) {
            Log.w(TAG, "STT not available - library or model missing")
            lastError = "STT library or model not installed"
            setState(SttState.ERROR)
            return
        }

        val modelDir = SttUtils.getModelDir()
        if (modelDir == null) {
            Log.e(TAG, "STT model dir is unavailable, engine stays uninitialized")
            lastError = "STT model directory unavailable"
            setState(SttState.ERROR)
            return
        }
        lastError = null
        setState(SttState.LOADING_MODEL)

        scope.launch {
            try {
                val handle = SttJniBridge.initEngine(modelDir.absolutePath, "auto")
                if (handle == 0L) {
                    Log.e(TAG, "STT engine init returned no handle for model dir ${modelDir.absolutePath} " +
                        "(model files: ${modelDir.listFiles()?.joinToString { it.name }})")
                    lastError = "Failed to initialize STT engine"
                    withContext(Dispatchers.Main) { setState(SttState.ERROR) }
                    return@launch
                }
                engineHandle = handle
                supportsStreaming = SttJniBridge.supportsStreaming(handle)
                withContext(Dispatchers.Main) { setState(SttState.READY) }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to init STT engine", e)
                lastError = "Engine init failed: ${e.message}"
                withContext(Dispatchers.Main) { setState(SttState.ERROR) }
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
        when (state) {
            SttState.READY -> doStartRecording(liveTranscription)
            SttState.ERROR -> cb.onError(lastError ?: "STT engine not available")
            else -> {
                if (startQueued) return
                startQueued = true
                // Queue start after init completes. Also wait out an in-flight
                // cancel/stop (redo right after cancel) instead of failing instantly.
                scope.launch {
                    var waited = 0L
                    while ((state == SttState.LOADING_MODEL || state == SttState.RECORDING
                        || state == SttState.TRANSCRIBING) && waited < 30_000L) {
                        delay(100)
                        waited += 100
                    }
                    startQueued = false
                    when (state) {
                        SttState.READY -> withContext(Dispatchers.Main) { doStartRecording(liveTranscription) }
                        SttState.ERROR -> cb.onError(lastError ?: "STT engine failed to start")
                        else -> cb.onError("Engine not ready (state: $state)")
                    }
                }
            }
        }
    }

    private fun doStartRecording(liveTranscription: Boolean) {
        if (state == SttState.RECORDING || state == SttState.TRANSCRIBING) return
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
        val gen = generation

        scope.launch {
            try {
                val raw = SttJniBridge.stopRecording(engineHandle)
                val result = CleanupClient.cleanupIfEnabled(appContext, raw)
                withContext(Dispatchers.Main) {
                    setState(SttState.READY)
                    if (gen == generation) callback?.onFinalResult(result)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop recording", e)
                withContext(Dispatchers.Main) {
                    setState(SttState.READY)
                    if (gen == generation) callback?.onError("Transcription failed: ${e.message}")
                }
            }
        }
    }

    fun cancelRecording() {
        if (state != SttState.RECORDING && state != SttState.TRANSCRIBING) return
        generation++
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
        generation++
        startQueued = false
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
        scope = CoroutineScope(Dispatchers.IO.limitedParallelism(1) + SupervisorJob())
    }

    private fun setState(newState: SttState) {
        state = newState
        callback?.onStateChanged(newState)
    }
}
