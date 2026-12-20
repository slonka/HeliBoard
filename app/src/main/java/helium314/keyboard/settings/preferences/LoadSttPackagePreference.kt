// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SttUtils
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.filePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

private const val TAG = "LoadSttPackagePreference"

@SuppressLint("ApplySharedPref")
@Composable
fun LoadSttPackagePreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var errorMessage: String? by rememberSaveable { mutableStateOf(null) }
    var extracting by rememberSaveable { mutableStateOf(false) }
    var extractingFile by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val prefs = ctx.protectedPrefs()
    val filesDir = ctx.filesDir.absolutePath
    val scope = rememberCoroutineScope()

    val launcher = filePicker { uri ->
        extracting = true
        extractingFile = ""
        scope.launch {
            val result = extractZip(uri, ctx.contentResolver, filesDir, prefs) { fileName ->
                extractingFile = fileName
            }
            if (result != null) {
                extracting = false
                errorMessage = result
            } else {
                Runtime.getRuntime().exit(0)
            }
        }
    }

    val sttLoaded = SttUtils.isSTTAvailable()

    Preference(
        name = setting.title,
        description = if (sttLoaded) stringResource(R.string.stt_package_loaded) else setting.description,
        onClick = { showDialog = true }
    )

    if (extracting) {
        ConfirmationDialog(
            onDismissRequest = { },
            onConfirmed = { },
            confirmButtonText = "",
            cancelButtonText = "",
            title = { Text(stringResource(R.string.stt_importing_title)) },
            content = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = extractingFile.ifEmpty { stringResource(R.string.stt_importing_starting) },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        )
    }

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
                showDialog = false
                showDeleteConfirm = true
            }
        )
    }

    if (showDeleteConfirm) {
        ConfirmationDialog(
            onDismissRequest = { showDeleteConfirm = false },
            onConfirmed = {
                showDeleteConfirm = false
                val libFile = File(filesDir, SttUtils.STT_LIB_FILE_NAME)
                libFile.setWritable(true)
                libFile.delete()
                File(filesDir, SttUtils.STT_ONNX_LIB_FILE_NAME).delete()
                File(filesDir, SttUtils.STT_MODEL_DIR).deleteRecursively()
                prefs.edit(commit = true) { remove(Settings.PREF_STT_LIBRARY_CHECKSUM) }
                Runtime.getRuntime().exit(0)
            },
            title = { Text(stringResource(R.string.stt_package_button_delete)) },
            content = { Text(stringResource(R.string.stt_delete_confirm_message)) }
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

/**
 * Extract the STT zip on a background thread.
 * Returns null on success, or an error message string on failure.
 */
@SuppressLint("ApplySharedPref")
private suspend fun extractZip(
    uri: Uri,
    contentResolver: android.content.ContentResolver,
    filesDir: String,
    prefs: android.content.SharedPreferences,
    onFile: (String) -> Unit,
): String? = withContext(Dispatchers.IO) {
    try {
        val inputStream = contentResolver.openInputStream(uri)
        if (inputStream == null) {
            Log.e(TAG, "could not open stt package zip at $uri")
            return@withContext "Could not open file"
        }
        val zipStream = ZipInputStream(inputStream)
        var entry = zipStream.nextEntry
        var foundLib = false
        var foundOnnx = false
        var foundModel = false
        val modelDir = File(filesDir, SttUtils.STT_MODEL_DIR)
        // extract into a fresh directory so files from an older package (e.g. an int8 model)
        // don't linger next to the new ones
        val tempModelDir = File(filesDir, SttUtils.STT_MODEL_DIR + "_new")
        tempModelDir.deleteRecursively()

        while (entry != null) {
            val name = entry.name
            when {
                name == SttUtils.STT_LIB_FILE_NAME || name.endsWith("/${SttUtils.STT_LIB_FILE_NAME}") -> {
                    withContext(Dispatchers.Main) { onFile(SttUtils.STT_LIB_FILE_NAME) }
                    val dest = File(filesDir, SttUtils.STT_LIB_FILE_NAME)
                    dest.setWritable(true)
                    dest.delete()
                    dest.outputStream().use { zipStream.copyTo(it) }
                    dest.setReadOnly()
                    val checksum = ChecksumCalculator.checksum(dest) ?: ""
                    prefs.edit(commit = true) { putString(Settings.PREF_STT_LIBRARY_CHECKSUM, checksum) }
                    foundLib = true
                }
                name == SttUtils.STT_ONNX_LIB_FILE_NAME || name.endsWith("/${SttUtils.STT_ONNX_LIB_FILE_NAME}") -> {
                    withContext(Dispatchers.Main) { onFile(SttUtils.STT_ONNX_LIB_FILE_NAME) }
                    val dest = File(filesDir, SttUtils.STT_ONNX_LIB_FILE_NAME)
                    dest.setWritable(true)
                    dest.delete()
                    dest.outputStream().use { zipStream.copyTo(it) }
                    dest.setReadOnly()
                    foundOnnx = true
                }
                name.startsWith("stt_model/") && !entry.isDirectory -> {
                    val fileName = name.removePrefix("stt_model/")
                    if (fileName.isNotEmpty()) {
                        withContext(Dispatchers.Main) { onFile(fileName) }
                        if (!tempModelDir.exists()) tempModelDir.mkdirs()
                        val dest = File(tempModelDir, fileName)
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
            tempModelDir.deleteRecursively()
            val missing = mutableListOf<String>()
            if (!foundLib) missing.add(SttUtils.STT_LIB_FILE_NAME)
            if (!foundOnnx) missing.add(SttUtils.STT_ONNX_LIB_FILE_NAME)
            if (!foundModel) missing.add("model files")
            return@withContext "Missing: ${missing.joinToString(", ")}"
        }

        // replace the model directory only after a successful extraction
        modelDir.deleteRecursively()
        if (!tempModelDir.renameTo(modelDir)) {
            tempModelDir.copyRecursively(modelDir, overwrite = true)
            tempModelDir.deleteRecursively()
        }

        null // success
    } catch (e: IOException) {
        File(filesDir, SttUtils.STT_MODEL_DIR + "_new").deleteRecursively()
        Log.e(TAG, "failed to extract stt package into $filesDir", e)
        "Failed to extract: ${e.message}"
    }
}
