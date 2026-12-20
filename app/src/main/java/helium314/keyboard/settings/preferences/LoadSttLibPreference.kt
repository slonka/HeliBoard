// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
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
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SttUtils
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.filePicker
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import androidx.core.content.edit

private const val TAG = "LoadSttLibPreference"

@SuppressLint("ApplySharedPref")
@Composable
fun LoadSttLibPreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    val prefs = ctx.protectedPrefs()
    val abi = Build.SUPPORTED_ABIS[0]
    val sttLibFile = File(ctx.filesDir?.absolutePath + File.separator + SttUtils.STT_LIB_FILE_NAME)
    val onnxLibFile = File(ctx.filesDir?.absolutePath + File.separator + SttUtils.STT_ONNX_LIB_FILE_NAME)

    var importingOnnx by rememberSaveable { mutableStateOf(false) }

    fun copyAndStoreLib(file: File, checksum: String) {
        sttLibFile.setWritable(true)
        sttLibFile.delete()
        prefs.edit(commit = true) { putString(Settings.PREF_STT_LIBRARY_CHECKSUM, checksum) }
        file.copyTo(sttLibFile)
        sttLibFile.setReadOnly()
        file.delete()
        Runtime.getRuntime().exit(0)
    }

    var tempFilePath: String? by rememberSaveable { mutableStateOf(null) }

    val sttLibLauncher = filePicker { uri ->
        val tmpfile = File(ctx.filesDir.absolutePath + File.separator + "tmpsttlib")
        try {
            val otherTemporaryFile = File(ctx.filesDir.absolutePath + File.separator + "tmpfile")
            FileUtils.copyContentUriToNewFile(uri, ctx, otherTemporaryFile)
            val inputStream = FileInputStream(otherTemporaryFile)
            val outputStream = FileOutputStream(tmpfile)
            outputStream.use {
                tmpfile.setReadOnly()
                FileUtils.copyStreamToOtherStream(inputStream, it)
            }
            otherTemporaryFile.delete()

            val checksum = ChecksumCalculator.checksum(tmpfile) ?: ""
            tempFilePath = tmpfile.absolutePath
        } catch (e: IOException) {
            Log.w(TAG, "failed to copy picked stt library to $tmpfile", e)
            tmpfile.delete()
        }
    }

    val onnxLibLauncher = filePicker { uri ->
        try {
            val otherTemporaryFile = File(ctx.filesDir.absolutePath + File.separator + "tmpfile")
            FileUtils.copyContentUriToNewFile(uri, ctx, otherTemporaryFile)
            onnxLibFile.setWritable(true)
            onnxLibFile.delete()
            otherTemporaryFile.copyTo(onnxLibFile)
            onnxLibFile.setReadOnly()
            otherTemporaryFile.delete()
        } catch (e: IOException) {
            Log.w(TAG, "failed to import onnx runtime library into $onnxLibFile", e)
        }
    }

    Preference(
        name = setting.title,
        description = if (SttUtils.sHaveSttLib) stringResource(R.string.stt_library_loaded) else null,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        ConfirmationDialog(
            onDismissRequest = { showDialog = false },
            onConfirmed = {
                showDialog = false
                importingOnnx = false
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream")
                sttLibLauncher.launch(intent)
            },
            confirmButtonText = stringResource(R.string.load_stt_library_button_load),
            title = { Text(stringResource(R.string.load_stt_library)) },
            content = { DownloadLinkContent(stringResource(R.string.load_stt_library_message, abi), Links.STT_LIB_DOWNLOAD) },
            neutralButtonText = if (sttLibFile.exists()) stringResource(R.string.load_stt_library_button_delete) else null,
            onNeutral = {
                sttLibFile.delete()
                onnxLibFile.delete()
                prefs.edit(commit = true) { remove(Settings.PREF_STT_LIBRARY_CHECKSUM) }
                Runtime.getRuntime().exit(0)
            }
        )
    }

    if (tempFilePath != null) {
        ConfirmationDialog(
            onDismissRequest = {
                File(tempFilePath!!).delete()
                tempFilePath = null
            },
            content = { Text(stringResource(R.string.stt_library_confirm_load, abi)) },
            onConfirmed = {
                val tempFile = File(tempFilePath!!)
                copyAndStoreLib(tempFile, ChecksumCalculator.checksum(tempFile) ?: "")
            }
        )
    }
}

@SuppressLint("ApplySharedPref")
@Composable
fun LoadSttOnnxLibPreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    val abi = Build.SUPPORTED_ABIS[0]
    val onnxLibFile = File(ctx.filesDir?.absolutePath + File.separator + SttUtils.STT_ONNX_LIB_FILE_NAME)

    val launcher = filePicker { uri ->
        try {
            val otherTemporaryFile = File(ctx.filesDir.absolutePath + File.separator + "tmpfile")
            FileUtils.copyContentUriToNewFile(uri, ctx, otherTemporaryFile)
            onnxLibFile.setWritable(true)
            onnxLibFile.delete()
            otherTemporaryFile.copyTo(onnxLibFile)
            onnxLibFile.setReadOnly()
            otherTemporaryFile.delete()
            Runtime.getRuntime().exit(0)
        } catch (e: IOException) {
            Log.w(TAG, "failed to import onnx runtime library into $onnxLibFile", e)
        }
    }

    Preference(
        name = setting.title,
        description = if (onnxLibFile.exists()) stringResource(R.string.stt_onnx_library_loaded) else null,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        ConfirmationDialog(
            onDismissRequest = { showDialog = false },
            onConfirmed = {
                showDialog = false
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream")
                launcher.launch(intent)
            },
            confirmButtonText = stringResource(R.string.load_stt_library_button_load),
            title = { Text(stringResource(R.string.load_stt_onnx_library)) },
            content = { DownloadLinkContent(stringResource(R.string.load_stt_onnx_library_message, abi), Links.STT_LIB_DOWNLOAD) },
            neutralButtonText = if (onnxLibFile.exists()) stringResource(R.string.load_stt_library_button_delete) else null,
            onNeutral = {
                onnxLibFile.delete()
                Runtime.getRuntime().exit(0)
            }
        )
    }
}

@Composable
private fun DownloadLinkContent(message: String, url: String) {
    val linkColor = MaterialTheme.colorScheme.primary
    val linkStyle = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    Column {
        Text(message)
        Spacer(Modifier.height(8.dp))
        val annotated = buildAnnotatedString {
            withLink(LinkAnnotation.Url(url, linkStyle)) {
                append(stringResource(R.string.stt_download_link))
            }
        }
        Text(text = annotated, style = MaterialTheme.typography.bodyMedium)
    }
}
