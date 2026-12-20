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
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SttUtils
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.filePicker
import java.io.File
import java.io.IOException

private const val TAG = "LoadSttModelPreference"

@SuppressLint("ApplySharedPref")
@Composable
fun LoadSttModelPreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    val modelDir = File(ctx.filesDir?.absolutePath + File.separator + SttUtils.STT_MODEL_DIR)
    val modelExists = modelDir.isDirectory && modelDir.listFiles()?.isNotEmpty() == true

    val launcher = filePicker { uri ->
        try {
            if (!modelDir.exists()) modelDir.mkdirs()
            // Use the URI's last path segment as filename, fallback to "model"
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "model"
            val destFile = File(modelDir, fileName)
            val tmpFile = File(ctx.filesDir.absolutePath + File.separator + "tmpsttmodel")
            FileUtils.copyContentUriToNewFile(uri, ctx, tmpFile)
            destFile.delete()
            tmpFile.copyTo(destFile)
            tmpFile.delete()
        } catch (e: IOException) {
            Log.w(TAG, "failed to import stt model into $modelDir", e)
        }
    }

    Preference(
        name = setting.title,
        description = if (modelExists) stringResource(R.string.stt_model_loaded, SttUtils.getModelFileSizeMb())
            else null,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        ConfirmationDialog(
            onDismissRequest = { showDialog = false },
            onConfirmed = {
                showDialog = false
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                launcher.launch(intent)
            },
            confirmButtonText = stringResource(R.string.stt_model_button_load),
            title = { Text(stringResource(R.string.load_stt_model)) },
            content = {
                val linkColor = MaterialTheme.colorScheme.primary
                val linkStyle = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
                Column {
                    Text(stringResource(R.string.load_stt_model_message))
                    Spacer(Modifier.height(8.dp))
                    val annotated = buildAnnotatedString {
                        withLink(LinkAnnotation.Url(Links.STT_MODEL_DOWNLOAD, linkStyle)) {
                            append(stringResource(R.string.stt_download_link))
                        }
                    }
                    Text(text = annotated, style = MaterialTheme.typography.bodyMedium)
                }
            },
            neutralButtonText = if (modelExists) stringResource(R.string.stt_model_button_delete) else null,
            onNeutral = {
                modelDir.deleteRecursively()
                showDialog = false
            }
        )
    }
}
