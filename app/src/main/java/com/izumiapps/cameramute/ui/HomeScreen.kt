package com.izumiapps.cameramute.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.device.DeviceVerification

/** ホーム画面の操作。[onEnable] と [onRestore] は、操作を受け付けたかを返す。 */
internal class HomeActions(
    val onEnable: () -> Boolean,
    val onRestore: () -> Boolean,
    val onRefresh: () -> Unit,
    val onReviewSafety: () -> Unit,
    val onAllowNotifications: () -> Unit,
    val onOpenNotificationSettings: () -> Unit,
    val onOpenSoundSettings: () -> Unit,
    val onOpenShizuku: () -> Unit,
    val onAllowShizuku: () -> Unit,
    val onShowShizukuHelp: () -> Unit,
    val onNavigate: (MainDestination) -> Unit,
    val onShowCompatibility: () -> Unit,
)

/**
 * ホーム画面。今の状態と、次に押す1つの操作を上部にまとめる。
 * 準備が残っていれば手順の一覧を出し、終わった手順には印を付ける。説明やヘルプは別画面に分ける。
 */
@Composable
internal fun HomeContent(uiState: MainUiState, actions: HomeActions) {
    // 未接続の間は準備の手順で案内する。
    val hideUnavailable = !uiState.isConnected()
    val stage = uiState.homeStage()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when (stage) {
            HomeStage.SETUP -> SetupCard(uiState, actions)
            HomeStage.READY, HomeStage.ACTIVE, HomeStage.CHECKING -> AssistCard(uiState, actions, stage)
            HomeStage.ATTENTION -> AttentionCard(uiState, actions)
        }
        ResultMessages(uiState, hideUnavailable)
        if (uiState.deviceVerification == DeviceVerification.SAME_MODEL_ANDROID) {
            Text(stringResource(R.string.ui_same_model_notice), style = MaterialTheme.typography.bodySmall)
        }
        if (uiState.deviceVerification == DeviceVerification.UNVERIFIED) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.ui_unverified_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.ui_unverified_audio_caution), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        TextButton(onClick = actions.onRefresh, enabled = !uiState.isBusy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_refresh))
        }
        Menu(actions)
        Text(stringResource(R.string.warning_respect_privacy), style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(R.string.affiliation_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.ui_device_details, uiState.deviceModel, uiState.deviceDisplay),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 個別の案内が必要な状態。状態名と、対処を1つだけ出す。 */
@Composable
private fun AttentionCard(uiState: MainUiState, actions: HomeActions) {
    val title = when (uiState.primaryStatus()) {
        PrimaryStatus.GENUINE -> stringResource(R.string.state_genuine)
        PrimaryStatus.MUTE_ASSIST_ACTIVE -> stringResource(R.string.state_mute_assist)
        PrimaryStatus.UNEXPECTED_VALUE -> stringResource(R.string.state_unexpected_value)
        PrimaryStatus.UNMANAGED_UNFORCED -> stringResource(R.string.state_unmanaged_unforced)
        else -> stringResource(R.string.state_unknown)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().testTag("home-status"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("home-status-title"))
            val unreadable = uiState.showsShizukuUnreadableGuide()
            val message = when (uiState.enableStep()) {
                EnableStep.READ_STATE -> if (unreadable) null else R.string.ui_preparation_read_state
                EnableStep.UNMANAGED -> R.string.ui_unmanaged_unforced_guidance
                EnableStep.UNEXPECTED -> R.string.ui_preparation_unexpected
                else -> null
            }
            message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
            if (unreadable) {
                Text(stringResource(R.string.home_shizuku_unreadable), style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("shizuku-unreadable-guide"))
                Button(onClick = actions.onShowShizukuHelp, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_shizuku_help))
                }
            }
            // 値は書き換えないが、変更した記録が残っていれば、戻せていない可能性を伝える。
            if (uiState.restorePending && uiState.primaryStatus() == PrimaryStatus.UNEXPECTED_VALUE) {
                Text(stringResource(R.string.home_unexpected_restore_unconfirmed), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("home-restore-unconfirmed"))
            }
            // 状態不明でも、変更した可能性があれば戻せる（純正状態・記録なし・未対応の値では押せない）。
            if (uiState.canRestore()) {
                OutlinedButton(onClick = { actions.onRestore() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_restore))
                }
            }
        }
    }
}

/** 詳しい説明・ヘルプへの入口。ホームには項目名だけを出す。 */
@Composable
private fun Menu(actions: HomeActions) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column {
            MenuRow(title = stringResource(R.string.menu_notes), tag = "menu-notes") { actions.onNavigate(MainDestination.NOTES) }
            HorizontalDivider()
            MenuRow(title = stringResource(R.string.ui_compatibility_title), tag = "menu-compatibility", onClick = actions.onShowCompatibility)
            HorizontalDivider()
            MenuRow(title = stringResource(R.string.menu_support), tag = "menu-support") { actions.onNavigate(MainDestination.SUPPORT) }
            HorizontalDivider()
            MenuRow(title = stringResource(R.string.menu_about), tag = "menu-about") { actions.onNavigate(MainDestination.ABOUT) }
        }
    }
}

@Composable
private fun MenuRow(title: String, tag: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(tag)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(AppIcons.Forward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
