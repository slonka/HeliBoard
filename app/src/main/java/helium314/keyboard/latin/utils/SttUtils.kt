// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.annotation.SuppressLint
import android.app.Application
import android.text.TextUtils
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.settings.Settings
import java.io.File

object SttUtils {
    private const val TAG = "SttUtils"

    const val STT_LIB_FILE_NAME = "libtranscribe.so"
    const val STT_ONNX_LIB_FILE_NAME = "libonnxruntime.so"
    const val STT_MODEL_DIR = "stt_model"

    @JvmStatic
    var sHaveSttLib = false
        private set

    private var sFilesDir: String? = null
    private var sFilesDirWarningShown = false

    init {
        sFilesDir = resolveFilesDir()
        if (BuildConfig.BUILD_TYPE != "nouserlib") {
            loadLibrary()
        }
    }

    /**
     * Loads the imported library once the device is in a state that allows it.
     *
     * Safe to call on every interface init: it returns immediately once the library is loaded. A device that
     * has not been unlocked yet cannot read the stored checksum, because that pref lives in credential
     * encrypted storage, so that case only waits for the next call instead of counting as a mismatch.
     * Without the retry a keyboard process started before the first unlock would stay without STT for its
     * whole lifetime.
     */
    @JvmStatic
    fun loadSttLibrary() {
        if (sHaveSttLib) return
        synchronized(this) {
            if (sHaveSttLib) return
            loadLibrary()
        }
    }

    private fun loadLibrary() {
        val filesDir = sFilesDir ?: return warnNoFilesDir()
        val sttLibFile = File(filesDir, STT_LIB_FILE_NAME)
        if (!sttLibFile.isFile) {
            Log.w(TAG, "$STT_LIB_FILE_NAME is not in $filesDir, STT stays unavailable until the library is imported")
            return
        }
        val app = currentApplication()
        if (app == null) {
            Log.w(TAG, "no application yet, cannot check the checksum of $STT_LIB_FILE_NAME, retrying later")
            return
        }
        val wantedChecksum = try {
            app.protectedPrefs().getString(Settings.PREF_STT_LIBRARY_CHECKSUM, null)
        } catch (t: IllegalStateException) {
            Log.w(TAG, "$STT_LIB_FILE_NAME is not loaded yet, retrying later: ${t.message}")
            return
        }
        if (wantedChecksum == null) {
            Log.w(TAG, "$STT_LIB_FILE_NAME is present but no checksum was stored for it, not loading it")
            return
        }
        val checksum = try {
            ChecksumCalculator.checksum(sttLibFile)
        } catch (t: Throwable) {
            Log.e(TAG, "could not read $STT_LIB_FILE_NAME to verify its checksum", t)
            return
        }
        if (!TextUtils.equals(wantedChecksum, checksum)) {
            Log.e(TAG, "checksum of $STT_LIB_FILE_NAME does not match the imported one " +
                "(stored $wantedChecksum, file is $checksum), deleting the file")
            sttLibFile.delete()
            return
        }
        try {
            // ONNX runtime has to be loaded before the transcribe library
            val onnxLibFile = File(filesDir, STT_ONNX_LIB_FILE_NAME)
            if (onnxLibFile.isFile) {
                System.load(onnxLibFile.absolutePath)
            } else {
                Log.w(TAG, "$STT_ONNX_LIB_FILE_NAME is missing, loading $STT_LIB_FILE_NAME may fail")
            }
            System.load(sttLibFile.absolutePath)
            sHaveSttLib = true
            Log.i(TAG, "loaded $STT_LIB_FILE_NAME")
        } catch (t: Throwable) {
            Log.e(TAG, "Could not load STT library", t)
        }
    }

    @JvmStatic
    fun modelExists(): Boolean {
        val dir = sFilesDir
        if (dir == null) {
            warnNoFilesDir()
            return false
        }
        val modelDir = File(dir, STT_MODEL_DIR)
        if (!modelDir.isDirectory) return false
        return modelDir.listFiles()?.isNotEmpty() == true
    }

    @JvmStatic
    fun isSTTAvailable(): Boolean = sHaveSttLib && modelExists()

    @JvmStatic
    fun getModelDir(): File? {
        val dir = sFilesDir
        if (dir == null) {
            warnNoFilesDir()
            return null
        }
        return File(dir, STT_MODEL_DIR)
    }

    @JvmStatic
    fun getModelFileSizeMb(): String {
        val modelDir = getModelDir() ?: return "0"
        if (!modelDir.isDirectory) return "0"
        val totalBytes = modelDir.listFiles()?.sumOf { it.length() } ?: 0L
        return "%.1f".format(totalBytes / (1024.0 * 1024.0))
    }

    @SuppressLint("SdCardPath")
    private fun resolveFilesDir(): String {
        val app = currentApplication() ?: return "/data/data/" + BuildConfig.APPLICATION_ID + "/files"
        return app.filesDir.absolutePath
    }

    private fun currentApplication(): Application? = try {
        Class.forName("android.app.ActivityThread")
            .getMethod("currentApplication").invoke(null) as? Application
    } catch (t: Throwable) {
        Log.w(TAG, "could not reach the application to locate the STT files", t)
        null
    }

    private fun warnNoFilesDir() {
        if (sFilesDirWarningShown) return
        sFilesDirWarningShown = true
        Log.w(TAG, "no files dir, neither the STT library nor its model can be found")
    }
}
