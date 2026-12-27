package com.izumiapps.cameramute.tile

import android.content.res.Resources
import android.service.quicksettings.Tile
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.audiopolicy.ForceUseState
import com.izumiapps.cameramute.shizuku.ShizukuConnectionState

/**
 * タイルの状態と見た目。名前はどの状態でも同じ。
 *
 * @param statusRes 注意が要るときの言葉。画面ではアイコンを「！」にし、読み上げでは言葉も伝える。
 * @param opensApp 押したら音設定を変えずにアプリを開く。表示する言葉とは独立に決める。
 */
internal data class TileAppearance(
    val state: Int,
    val subtitleRes: Int,
    val statusRes: Int? = null,
    val opensApp: Boolean = false,
) {
    val iconRes: Int get() = if (statusRes == null) R.drawable.ic_tile_camera_mute else R.drawable.ic_tile_attention

    /** 画面に出る副題。「！」のときは、状態の言葉を画面に出さない。 */
    val shownSubtitleRes: Int? get() = subtitleRes.takeIf { statusRes == null }

    /** 読み上げ用。 */
    fun contentDescription(resources: Resources): String = listOfNotNull(
        resources.getString(R.string.tile_placed_label),
        statusRes?.let(resources::getString),
    ).joinToString("、")
}

/**
 * 灰色（押せない）にするのは切り替え中だけ。接続できないなど状態を確かめられないときは、
 * 押してアプリを開けるようにし、アイコンで通常のオフと区別する（実際の音設定は無音のままのことがある）。
 * 未対応の起動方式は保持中の音設定より優先して伝える。
 */
internal fun tileAppearance(
    connection: ShizukuConnectionState,
    forceUseState: ForceUseState?,
    isBusy: Boolean,
    silentOrVibrate: Boolean,
): TileAppearance {
    if (isBusy) return TileAppearance(Tile.STATE_UNAVAILABLE, R.string.state_unknown)
    if (connection == ShizukuConnectionState.UNSUPPORTED_BACKEND) {
        return needsApp(R.string.state_shizuku_unsupported_backend, R.string.tile_status_needs_check)
    }
    if (connection != ShizukuConnectionState.READY) {
        return needsApp(R.string.state_unknown, R.string.tile_status_disconnected)
    }
    return when (forceUseState) {
        ForceUseState.GenuineEnforced -> TileAppearance(Tile.STATE_INACTIVE, R.string.state_genuine)
        // 設定はオンのままでも、マナーモードを解除すると音が鳴ることがある。
        ForceUseState.MuteAssistActive -> TileAppearance(
            Tile.STATE_ACTIVE,
            R.string.state_mute_assist,
            R.string.tile_status_ringer_normal.takeUnless { silentOrVibrate },
        )
        ForceUseState.UnmanagedUnforced -> needsApp(R.string.state_unmanaged_unforced, R.string.tile_status_needs_check)
        is ForceUseState.Unexpected -> needsApp(R.string.state_unexpected_value, R.string.tile_status_needs_check)
        null -> needsApp(R.string.state_unknown, R.string.tile_status_needs_check)
    }
}

private fun needsApp(subtitleRes: Int, statusRes: Int) =
    TileAppearance(Tile.STATE_INACTIVE, subtitleRes, statusRes, opensApp = true)
