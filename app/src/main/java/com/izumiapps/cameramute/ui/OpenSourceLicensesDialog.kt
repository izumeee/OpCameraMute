package com.izumiapps.cameramute.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.unit.dp
import com.izumiapps.cameramute.R

/** 画面に全文を表示する第三者のライセンス。[assetPath] の全文をAPKへ同梱する。 */
internal data class OpenSourceLicense(
    val name: String,
    val license: String,
    val assetPath: String,
    @param:StringRes val components: Int? = null,
)

// MITは著作権表示と許諾表示、Apache-2.0はライセンス全文を複製物に含める条件のため、全文を同梱する。
// 実行時の依存を追加・変更したときは、各POMのライセンスを確認してこの一覧と全文を更新する。
internal val openSourceLicenses = listOf(
    OpenSourceLicense(
        name = "Noto Sans JP",
        license = "SIL Open Font License 1.1",
        assetPath = "licenses/noto_sans_jp_OFL.txt",
    ),
    OpenSourceLicense(
        name = "Shizuku API / Provider",
        license = "MIT License",
        assetPath = "licenses/shizuku_api_MIT.txt",
    ),
    OpenSourceLicense(
        name = "AndroidX / Kotlin / kotlinx",
        license = "Apache License 2.0",
        assetPath = "licenses/apache_license_2.0.txt",
        components = R.string.ui_open_source_apache_components,
    ),
)

@Composable
fun OpenSourceLicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val texts = remember(context) {
        openSourceLicenses.map { entry ->
            context.assets.open(entry.assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_action_open_source_licenses)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                openSourceLicenses.forEachIndexed { index, entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(entry.name, style = MaterialTheme.typography.titleSmall)
                        Text(entry.license, style = MaterialTheme.typography.labelMedium)
                        entry.components?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
                        SelectionContainer {
                            Text(texts[index], style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
