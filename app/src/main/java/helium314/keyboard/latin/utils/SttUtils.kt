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

    init {
        @SuppressLint("SdCardPath")
        var filesDir = "/data/data/" + BuildConfig.APPLICATION_ID + "/files"
        val app = currentApplication()
        if (app?.filesDir != null)
            filesDir = app.filesDir.absolutePath
        sFilesDir = filesDir

        if (BuildConfig.BUILD_TYPE != "nouserlib") {
            loadLibrary(filesDir, app)
        }
    }

    private fun currentApplication(): Application? {
        return try {
            Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication").invoke(null) as? Application
        } catch (_: Exception) {
            null
        }
    }

    private fun loadLibrary(filesDir: String, app: Application?) {
        val sttLibFile = File(filesDir, STT_LIB_FILE_NAME)
        if (!sttLibFile.isFile) return
        if (app == null) return

        try {
            val wantedChecksum = app.protectedPrefs()
                .getString(Settings.PREF_STT_LIBRARY_CHECKSUM, null) ?: return

            val checksum = ChecksumCalculator.checksum(sttLibFile)
            if (!TextUtils.equals(wantedChecksum, checksum)) {
                sttLibFile.delete()
                return
            }

            // Load ONNX runtime first if present (must be loaded before transcribe lib)
            val onnxLibFile = File(filesDir, STT_ONNX_LIB_FILE_NAME)
            if (onnxLibFile.isFile) {
                System.load(onnxLibFile.absolutePath)
            }
            System.load(sttLibFile.absolutePath)
            sHaveSttLib = true
        } catch (t: Throwable) {
            if (t !is IllegalStateException || t.message != "SharedPreferences in credential encrypted storage are not available until after user is unlocked")
                Log.w(TAG, "Could not load STT library", t)
        }
    }

    @JvmStatic
    fun modelExists(): Boolean {
        val dir = sFilesDir ?: return false
        val modelDir = File(dir, STT_MODEL_DIR)
        if (!modelDir.isDirectory) return false
        return modelDir.listFiles()?.isNotEmpty() == true
    }

    @JvmStatic
    fun isSTTAvailable(): Boolean = sHaveSttLib && modelExists()

    @JvmStatic
    fun getModelDir(): File? {
        val dir = sFilesDir ?: return null
        return File(dir, STT_MODEL_DIR)
    }

    @JvmStatic
    fun getModelFileSizeMb(): String {
        val modelDir = getModelDir() ?: return "0"
        if (!modelDir.isDirectory) return "0"
        val totalBytes = modelDir.listFiles()?.sumOf { it.length() } ?: 0L
        return "%.1f".format(totalBytes / (1024.0 * 1024.0))
    }

    /** Force loading - called from LatinIME.onInitializeInterface() */
    @JvmStatic
    fun loadSttLibrary() {
        if (sHaveSttLib) return
        val dir = sFilesDir ?: return
        synchronized(this) {
            if (sHaveSttLib) return
            // The first attempt in init may have failed before user unlock (credential
            // encrypted prefs unavailable), retry once per interface init until it loads.
            loadLibrary(dir, currentApplication())
        }
    }
}
