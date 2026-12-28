package com.izumiapps.cameramute.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.izumiapps.cameramute.R

/** 操作の結果の知らせ。[hideUnavailable] では、準備の手順で案内している未接続の知らせを重ねない。 */
@Composable
internal fun ResultMessages(uiState: MainUiState, hideUnavailable: Boolean) {
    val unavailable = setOf(
        stringResource(R.string.assist_shizuku_unavailable),
        stringResource(R.string.shizuku_unsupported_backend_guidance),
    )
    // 準備方法を案内している間は、赤字では失敗だけを伝え、別の対処を並べない。
    val readError = stringResource(R.string.assist_audio_operation_failed)
    val readErrorOnly = stringResource(R.string.assist_audio_operation_failed_brief)
    val unreadable = uiState.showsShizukuUnreadableGuide()
    uiState.lastMessage
        ?.takeUnless { hideUnavailable && it in unavailable }
        ?.let { if (unreadable && it == readError) readErrorOnly else it }
        ?.let { message ->
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("home-message"),
            )
        }
}
