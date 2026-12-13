// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.stt

/**
 * JNI bridge to the transcribe-rs native library.
 * The actual .so is built in a separate repository and imported by the user.
 * Function signatures define the contract between HeliBoard and the native library.
 */
object SttJniBridge {
    /** Initialize engine with model path and engine type. Returns a context handle. */
    external fun initEngine(modelPath: String, engineType: String): Long

    /** Free engine resources. */
    external fun freeEngine(handle: Long)

    /** Start audio recording and transcription. Audio captured via CPAL on the Rust side. */
    external fun startRecording(handle: Long)

    /** Stop recording and return final transcription text. */
    external fun stopRecording(handle: Long): String

    /** Cancel ongoing recording without producing a result. */
    external fun cancelRecording(handle: Long)

    /** Get partial transcription result (for streaming-capable engines). Returns null if not available. */
    external fun getPartialResult(handle: Long): String?

    /** Get system info string from the native library. */
    external fun getSystemInfo(): String

    /** Check if the loaded engine supports streaming/partial results. */
    external fun supportsStreaming(handle: Long): Boolean

    /** Get RMS amplitude of recent audio (0.0 to 1.0) for waveform visualization. */
    external fun getAudioAmplitude(handle: Long): Float
}
