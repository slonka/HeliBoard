// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.annotation.SuppressLint
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.SttUtils
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.filePicker
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

@SuppressLint("ApplySharedPref")
@Composable
fun LoadSttPackagePreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var errorMessage: String? by rememberSaveable { mutableStateOf(null) }
    val ctx = LocalContext.current
    val prefs = ctx.protectedPrefs()
    val filesDir = ctx.filesDir.absolutePath

    val launcher = filePicker { uri ->
        try {
            val inputStream = ctx.contentResolver.openInputStream(uri) ?: return@filePicker
            val zipStream = ZipInputStream(inputStream)
            var entry = zipStream.nextEntry
            var foundLib = false
            var foundOnnx = false
            var foundModel = false
            val modelDir = File(filesDir, SttUtils.STT_MODEL_DIR)

            while (entry != null) {
                val name = entry.name
                when {
                    // libtranscribe.so at root of zip
                    name == SttUtils.STT_LIB_FILE_NAME || name.endsWith("/${SttUtils.STT_LIB_FILE_NAME}") -> {
                        val dest = File(filesDir, SttUtils.STT_LIB_FILE_NAME)
                        dest.setWritable(true)
                        dest.delete()
                        dest.outputStream().use { zipStream.copyTo(it) }
                        dest.setReadOnly()
                        val checksum = ChecksumCalculator.checksum(dest) ?: ""
                        prefs.edit(commit = true) { putString(Settings.PREF_STT_LIBRARY_CHECKSUM, checksum) }
                        foundLib = true
                    }
                    // libonnxruntime.so at root of zip
                    name == SttUtils.STT_ONNX_LIB_FILE_NAME || name.endsWith("/${SttUtils.STT_ONNX_LIB_FILE_NAME}") -> {
                        val dest = File(filesDir, SttUtils.STT_ONNX_LIB_FILE_NAME)
                        dest.setWritable(true)
                        dest.delete()
                        dest.outputStream().use { zipStream.copyTo(it) }
                        dest.setReadOnly()
                        foundOnnx = true
                    }
                    // Model files inside stt_model/ directory
                    name.startsWith("stt_model/") && !entry.isDirectory -> {
                        val fileName = name.removePrefix("stt_model/")
                        if (fileName.isNotEmpty()) {
                            if (!modelDir.exists()) modelDir.mkdirs()
                            val dest = File(modelDir, fileName)
                            dest.outputStream().use { zipStream.copyTo(it) }
                            foundModel = true
                        }
                    }
                }
                zipStream.closeEntry()
                entry = zipStream.nextEntry
            }
            zipStream.close()

            if (!foundLib || !foundOnnx || !foundModel) {
                val missing = mutableListOf<String>()
                if (!foundLib) missing.add(SttUtils.STT_LIB_FILE_NAME)
                if (!foundOnnx) missing.add(SttUtils.STT_ONNX_LIB_FILE_NAME)
                if (!foundModel) missing.add("model files")
                errorMessage = "Missing: ${missing.joinToString(", ")}"
                return@filePicker
            }

            Runtime.getRuntime().exit(0)
        } catch (e: IOException) {
            errorMessage = "Failed to extract: ${e.message}"
        }
    }

    val sttLoaded = SttUtils.isSTTAvailable()

    Preference(
        name = setting.title,
        description = if (sttLoaded) stringResource(R.string.stt_package_loaded) else setting.description,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        val linkColor = MaterialTheme.colorScheme.primary
        val linkStyle = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
        ConfirmationDialog(
            onDismissRequest = { showDialog = false },
            onConfirmed = {
                showDialog = false
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip")
                launcher.launch(intent)
            },
            confirmButtonText = stringResource(R.string.stt_package_button_load),
            title = { Text(stringResource(R.string.load_stt_package)) },
            content = {
                Column {
                    Text(stringResource(R.string.load_stt_package_message))
                    Spacer(Modifier.height(8.dp))
                    val annotated = buildAnnotatedString {
                        withLink(LinkAnnotation.Url(Links.STT_LIB_DOWNLOAD, linkStyle)) {
                            append(stringResource(R.string.stt_download_link))
                        }
                    }
                    Text(text = annotated, style = MaterialTheme.typography.bodyMedium)
                }
            },
            neutralButtonText = if (sttLoaded) stringResource(R.string.stt_package_button_delete) else null,
            onNeutral = {
                File(filesDir, SttUtils.STT_LIB_FILE_NAME).delete()
                File(filesDir, SttUtils.STT_ONNX_LIB_FILE_NAME).delete()
                File(filesDir, SttUtils.STT_MODEL_DIR).deleteRecursively()
                prefs.edit(commit = true) { remove(Settings.PREF_STT_LIBRARY_CHECKSUM) }
                Runtime.getRuntime().exit(0)
            }
        )
    }

    if (errorMessage != null) {
        ConfirmationDialog(
            onDismissRequest = { errorMessage = null },
            onConfirmed = { errorMessage = null },
            cancelButtonText = "",
            title = { Text(stringResource(R.string.stt_package_error_title)) },
            content = { Text(errorMessage!!) }
        )
    }
}
