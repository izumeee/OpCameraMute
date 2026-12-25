package com.izumiapps.cameramute.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.izumiapps.cameramute.R

/** スイッチの見た目。読み戻すまではオン・オフを示さず、同じ位置で確認中を示す。 */
private enum class AssistSwitchDisplay(val status: Int, val thumbOffset: Dp) {
    OFF(R.string.home_assist_off, 0.dp),
    CHECKING(R.string.home_assist_checking, 16.dp),
    ON(R.string.home_assist_on, 32.dp),
}

/** 色とつまみの位置を同じ長さで切り替える。 */
private const val ASSIST_SWITCH_ANIMATION_MILLIS = 220

/**
 * オンにする操作にもオフにする操作にも、同じ種別で応える。
 * オフ専用の `ToggleOff` は、端末の振動が対応していないと再生されない（Reno13 Aで確認）。
 */
private val ASSIST_SWITCH_HAPTIC = HapticFeedbackType.ToggleOn

/** ホーム上部の「無音補助」。カード全体が、実際の状態に連動する1つのスイッチになる。 */
@Composable
internal fun AssistCard(uiState: MainUiState, actions: HomeActions, stage: HomeStage) {
    val active = stage == HomeStage.ACTIVE
    val display = when {
        uiState.isBusy -> AssistSwitchDisplay.CHECKING
        active -> AssistSwitchDisplay.ON
        else -> AssistSwitchDisplay.OFF
    }
    val status = stringResource(display.status)
    val accent by animateColorAsState(
        targetValue = display.accent(),
        animationSpec = tween(ASSIST_SWITCH_ANIMATION_MILLIS),
        label = "assistColor",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().testTag("home-assist")
                .clip(MaterialTheme.shapes.large)
                .background(accent.copy(alpha = 0.12f).compositeOver(MaterialTheme.colorScheme.surface))
                .then(assistSwitchControl(uiState, actions, display, status))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_assist), modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, color = accent)
                // 「確認中」だけが折り返す幅でも、スイッチの高さと位置を保つ。
                Box(Modifier.clearAndSetSemantics {}) {
                    val style = MaterialTheme.typography.titleMedium
                    if (display != AssistSwitchDisplay.CHECKING) {
                        Text(stringResource(R.string.home_assist_checking), style = style, color = Color.Transparent)
                    }
                    Text(status, style = style, color = accent)
                }
            }
            AssistSwitchTrack(display, accent)
        }
        Text(stringResource(R.string.home_restore_note), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.home_active_shizuku_note), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.warning_active_banner), style = MaterialTheme.typography.bodySmall)
        if (active) ActiveAssistCautions(uiState, actions)
    }
}

@Composable
private fun AssistSwitchDisplay.accent(): Color {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    return when (this) {
        AssistSwitchDisplay.CHECKING -> colors.onSurfaceVariant
        AssistSwitchDisplay.ON -> if (dark) Color(0xFFFFB4AC) else Color(0xFFB3261E)
        AssistSwitchDisplay.OFF -> if (dark) Color(0xFFA5C9FF) else Color(0xFF135DB0)
    }
}

/** 操作と読み上げをカード全体に集約する。確認中は操作を受け付けず、状態だけを伝える。 */
@Composable
private fun assistSwitchControl(
    uiState: MainUiState,
    actions: HomeActions,
    display: AssistSwitchDisplay,
    status: String,
): Modifier {
    val haptics = LocalHapticFeedback.current
    return if (display == AssistSwitchDisplay.CHECKING) {
        Modifier.semantics(mergeDescendants = true) {
            disabled()
            stateDescription = status
        }
    } else {
        val on = display == AssistSwitchDisplay.ON
        val action = stringResource(if (on) R.string.action_restore else R.string.action_enable)
        Modifier.semantics {
            stateDescription = status
            onClick(label = action, action = null)
        }.toggleable(
            value = on,
            role = Role.Switch,
            enabled = if (on) uiState.canRestore() else uiState.canEnable(),
            onValueChange = { turnOn ->
                // 受け付けた操作にだけ触覚で応える（端末のタッチ操作時の振動設定に従う）。再描画の前に届いて
                // 破棄されたタップには応えない。結果は読み戻した後の表示で伝える。
                val accepted = if (turnOn) actions.onEnable() else actions.onRestore()
                if (accepted) haptics.performHapticFeedback(ASSIST_SWITCH_HAPTIC)
            },
        )
    }
}

/** 操作と読み上げはカードに集約し、つまみに独立したタップ領域を作らない。 */
@Composable
private fun AssistSwitchTrack(display: AssistSwitchDisplay, accent: Color) {
    val thumbOffset by animateDpAsState(
        targetValue = display.thumbOffset,
        animationSpec = tween(ASSIST_SWITCH_ANIMATION_MILLIS),
        label = "assistThumb",
    )
    Box(Modifier.testTag("assist-track").size(80.dp, 48.dp).background(accent, CircleShape).padding(5.dp)) {
        Box(
            Modifier.offset { IntOffset(thumbOffset.roundToPx(), 0) }.size(38.dp)
                .background(MaterialTheme.colorScheme.surface, CircleShape)
                .testTag("assist-thumb").clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            if (display == AssistSwitchDisplay.CHECKING) {
                CircularProgressIndicator(Modifier.size(24.dp), color = accent, strokeWidth = 3.dp)
            }
        }
    }
}

/** 無音補助中だけ出す注意。着信モード、状態通知の順に、対処の入口と一緒に出す。 */
@Composable
private fun ActiveAssistCautions(uiState: MainUiState, actions: HomeActions) {
    if (!uiState.silentOrVibrate) {
        Text(stringResource(R.string.home_active_ringer_normal), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("active-ringer-normal"))
        TextButton(onClick = actions.onOpenSoundSettings) {
            Text(stringResource(R.string.ui_action_open_sound_settings))
        }
    }
    if (!uiState.notificationPermissionGranted) {
        Text(stringResource(R.string.home_active_notifications_off), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
        TextButton(onClick = actions.onOpenNotificationSettings) {
            Text(stringResource(R.string.ui_action_open_notification_settings))
        }
    }
}
