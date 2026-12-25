package com.izumiapps.cameramute.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.izumiapps.cameramute.BuildConfig
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.device.DeviceVerification

/** 注意事項の画面。利用前の同意で示した内容と、この端末での検証状況をいつでも読み直せるようにする。 */
@Composable
internal fun NotesContent(uiState: MainUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        WarningSection()
        when (uiState.deviceVerification) {
            DeviceVerification.UNVERIFIED ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ui_unverified_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.ui_unverified_body))
                        Text(stringResource(R.string.ui_unverified_audio_caution))
                    }
                }
            DeviceVerification.SAME_MODEL_ANDROID ->
                Text(stringResource(R.string.ui_same_model_notice), style = MaterialTheme.typography.bodySmall)
            DeviceVerification.EXACT_BUILD ->
                Text(stringResource(R.string.ui_verified_method_notice), style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.ui_check_actual_audio), style = MaterialTheme.typography.bodySmall)
    }
}

/** 利用前の注意事項。同意のダイアログと注意事項の画面で同じ内容を出す。読みやすいよう、1項目ずつ箇条書きにする。 */
@Composable
internal fun WarningSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            R.string.warning_respect_privacy,
            R.string.warning_scope,
            R.string.warning_silent_recommended,
            R.string.warning_force_stop,
            R.string.warning_manual_restore,
            R.string.warning_untested_scope,
        ).forEach { Bullet(stringResource(it)) }
    }
}

@Composable
private fun Bullet(text: String) {
    Row {
        Text("・", modifier = Modifier.width(16.dp), style = MaterialTheme.typography.bodySmall)
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}

/** アプリについての画面。版の番号と、非公式アプリである旨を示す。 */
@Composable
internal fun AboutContent() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
            Text(stringResource(R.string.affiliation_disclaimer), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** ヘルプ・その他の画面。準備方法と規約類への入口をまとめる。 */
@Composable
internal fun SupportContent(
    onShizukuHelp: () -> Unit,
    onPrivacy: () -> Unit,
    onOpenSourceLicenses: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onShizukuHelp, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_shizuku_help))
        }
        TextButton(onClick = onPrivacy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ui_action_privacy_policy))
        }
        TextButton(onClick = onOpenSourceLicenses, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ui_action_open_source_licenses))
        }
    }
}
