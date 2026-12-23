// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

object Thumbs {

    fun decode(file: File, maxDimension: Int): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth > 0 && bounds.outWidth / sample > maxDimension) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, options)
    }
}
