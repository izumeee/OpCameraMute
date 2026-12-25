package com.izumiapps.cameramute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.shizuku.ShizukuConnectionState

/** 準備の手順。終わった手順に印を付け、次の手順だけを開いて操作を出す。 */
@Composable
internal fun SetupCard(uiState: MainUiState, actions: HomeActions) {
    val current = uiState.currentSetupStep()
    Card(modifier = Modifier.fillMaxWidth().testTag("home-setup")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.home_setup_title), style = MaterialTheme.typography.titleLarge)
            SetupStep.entries.forEachIndexed { index, step ->
                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                SetupStepRow(
                    number = index + 1,
                    title = stringResource(step.title()),
                    done = uiState.isSetupStepDone(step),
                    current = step == current,
                    tag = "setup-${step.name.lowercase()}",
                ) {
                    if (step == current) SetupStepBody(step, uiState, actions)
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    number: Int,
    title: String,
    done: Boolean,
    current: Boolean,
    tag: String,
    body: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.heightIn(min = 40.dp)) {
            StepMarker(number, done, current)
            val completed = stringResource(R.string.home_setup_done)
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                color = if (done || current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                // 完了は左のチェックで示し、読み上げでは手順名と一緒に伝える。
                modifier = Modifier.weight(1f).semantics { if (done) stateDescription = completed },
            )
        }
        Box(Modifier.padding(start = 40.dp)) { body() }
    }
}

@Composable
private fun StepMarker(number: Int, done: Boolean, current: Boolean) {
    val container = when {
        done -> MaterialTheme.colorScheme.primary
        current -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when {
        done -> MaterialTheme.colorScheme.onPrimary
        current -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = if (done || current) container else Color.Transparent,
        contentColor = content,
        border = if (done || current) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.size(28.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (done) Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            else Text("$number", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SetupStepBody(step: SetupStep, uiState: MainUiState, actions: HomeActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (step) {
            SetupStep.CONNECT -> {
                if (uiState.restorePending) {
                    Text(stringResource(R.string.home_setup_state_unknown), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("setup-state-unknown"))
                }
                ShizukuConnectSteps(uiState, actions)
            }
            SetupStep.CONSENT -> {
                // 注意事項は、接続して通常の音設定を読み取れてから開く（ダイアログを出す条件とそろえる）。
                Button(onClick = actions.onReviewSafety, enabled = uiState.primaryStatus() == PrimaryStatus.GENUINE,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.home_setup_action_consent))
                }
            }
            SetupStep.NOTIFICATIONS -> {
                Text(stringResource(R.string.home_setup_notifications), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = actions.onAllowNotifications, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ui_action_allow_notifications))
                }
                Text(stringResource(R.string.home_setup_notification_channel), style = MaterialTheme.typography.bodySmall)
                // 許可を2回断ると、許可の確認は表示されなくなる。そのときは設定から許可してもらう。
                TextButton(onClick = actions.onOpenNotificationSettings, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ui_action_open_notification_settings))
                }
            }
            SetupStep.SILENT_MODE -> {
                Text(stringResource(R.string.home_setup_silent), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = actions.onOpenSoundSettings, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ui_action_open_sound_settings))
                }
            }
        }
    }
}

/** Shizukuでの接続手順。状態ごとに、次の1操作だけを出す。 */
@Composable
private fun ShizukuConnectSteps(uiState: MainUiState, actions: HomeActions) {
    when (uiState.shizukuState) {
        ShizukuConnectionState.READY -> Unit
        ShizukuConnectionState.PERMISSION_DENIED -> {
            Text(stringResource(R.string.home_setup_allow_shizuku), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = actions.onAllowShizuku, enabled = uiState.canRequestShizukuPermission(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_request_shizuku_permission))
            }
        }
        ShizukuConnectionState.UNSUPPORTED_BACKEND -> {
            Text(stringResource(R.string.home_setup_restart_shizuku), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = actions.onOpenShizuku, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_open_shizuku))
            }
        }
        ShizukuConnectionState.NOT_AVAILABLE -> {
            Text(stringResource(R.string.home_setup_connect_shizuku), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = actions.onOpenShizuku, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_open_shizuku))
            }
        }
    }
    TextButton(onClick = actions.onShowShizukuHelp, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.action_shizuku_help))
    }
}

private fun SetupStep.title(): Int = when (this) {
    SetupStep.CONNECT -> R.string.home_setup_step_connect
    SetupStep.CONSENT -> R.string.home_setup_step_consent
    SetupStep.NOTIFICATIONS -> R.string.home_setup_step_notifications
    SetupStep.SILENT_MODE -> R.string.home_setup_step_silent
}
