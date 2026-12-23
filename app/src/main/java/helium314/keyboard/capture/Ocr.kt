// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

object Ocr {
    private const val LANGS = "eng+pol"
    private val LANG_FILES = listOf("eng", "pol")

    @Volatile
    private var api: TessBaseAPI? = null

    fun recognize(context: Context, bitmap: Bitmap): String {
        val tess = ensure(context.applicationContext)
        synchronized(tess) {
            tess.clear()
            tess.setImage(bitmap)
            return tess.utF8Text?.trim().orEmpty()
        }
    }

    private fun ensure(context: Context): TessBaseAPI {
        api?.let { return it }
        synchronized(this) {
            api?.let { return it }
            val dataDir = File(context.filesDir, "tessdata").apply { mkdirs() }
            for (lang in LANG_FILES) {
                val out = File(dataDir, "$lang.traineddata")
                if (out.length() == 0L) {
                    context.assets.open("tessdata/$lang.traineddata").use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    }
                }
            }
            val tess = TessBaseAPI()
            if (!tess.init(context.filesDir.absolutePath, LANGS)) {
                throw IllegalStateException("Tesseract init failed")
            }
            api = tess
            return tess
        }
    }
}
