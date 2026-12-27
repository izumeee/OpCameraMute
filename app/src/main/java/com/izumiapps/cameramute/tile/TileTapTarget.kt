package com.izumiapps.cameramute.tile

import android.content.Context
import android.service.quicksettings.Tile
import androidx.core.content.edit

/**
 * 表示中のタイルを押したらアプリを開くかどうか。描画のたびに保存し、タップ時に読む。
 * サービスが作り直されても、SystemUIに残っている表示と食い違わないようにする。
 */
internal class TileTapTarget(context: Context) {
    private val preferences = context.getSharedPreferences("quick_settings_tile", Context.MODE_PRIVATE)

    val opensApp: Boolean get() = preferences.getBoolean(KEY_OPENS_APP, false)

    /**
     * 切り替え中（押せない）の表示では書き換えない。直前の「！」へのタップが遅れて届いても、
     * 音設定を変えずにアプリを開く。
     */
    fun remember(appearance: TileAppearance) {
        if (appearance.state == Tile.STATE_UNAVAILABLE) return
        preferences.edit { putBoolean(KEY_OPENS_APP, appearance.opensApp) }
    }

    private companion object {
        const val KEY_OPENS_APP = "opens_app"
    }
}
