package com.izumiapps.cameramute.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.izumiapps.cameramute.R

internal enum class BundledLicense(@StringRes val title: Int, val component: String, val asset: String) {
    Font(R.string.ui_action_font_license, "Noto Sans JP", "licenses/noto_sans_jp_OFL.txt"),
    Shizuku(R.string.ui_action_shizuku_license, "Shizuku API / Provider", "licenses/shizuku_api_MIT.txt"),
}

@Composable
internal fun LicenseDialog(license: BundledLicense, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val text = remember(context, license) {
        context.assets.open(license.asset).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(license.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(license.component, style = MaterialTheme.typography.titleSmall)
                SelectionContainer {
                    Text(text, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
