package com.izumiapps.cameramute.tile

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.service.quicksettings.TileService
import com.izumiapps.cameramute.CameraSoundAssistApp
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine

/** アプリと同じ同意・通知条件で手動切替を行う。 */
class CameraSoundAssistTileService : TileService() {

    private var scope: CoroutineScope? = null

    /** パネルを開いたままマナーモードを切り替えても、表示を合わせる。 */
    private val ringerModeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = renderTileState()
    }
    private var watchingRingerMode = false

    /** 押した後の処理は、パネルが閉じても（ロック解除の間も）続ける。 */
    private val clickScope = MainScope()
    private val afterUnlockRequests = AfterUnlockRequests(clickScope)

    override fun onStartListening() {
        super.onStartListening()
        scope?.cancel()
        scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val app = application as CameraSoundAssistApp
        if (!watchingRingerMode) {
            registerReceiver(
                ringerModeReceiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION), RECEIVER_NOT_EXPORTED,
            )
            watchingRingerMode = true
        }
        scope?.launch {
            combine(app.manualAssistController.state, app.shizukuGateway.connectionState) { _, _ -> Unit }
                .collect { renderTileState() }
        }
        scope?.launch {
            app.shizukuGateway.connectionState.refreshOnReady {
                // 通知シェードを開いただけの自動の再確認。画面と共有している切り替え結果の案内は消さない。
                app.manualAssistController.refresh(keepTileNotice = true)
            }
        }
    }

    override fun onStopListening() {
        super.onStopListening()
        scope?.cancel()
        scope = null
        stopWatchingRingerMode()
    }

    override fun onDestroy() {
        stopWatchingRingerMode()
        super.onDestroy()
    }

    private fun stopWatchingRingerMode() {
        if (!watchingRingerMode) return
        unregisterReceiver(ringerModeReceiver)
        watchingRingerMode = false
    }

    override fun onClick() {
        super.onClick()
        if (TileTapTarget(this).opensApp) {
            afterUnlockRequests.newTap()
            openApp()
        } else afterUnlockRequests.tap(::handleClick)
    }

    private suspend fun handleClick(tap: Int) {
        val controller = (application as CameraSoundAssistApp).manualAssistController
        var unlockRequired = false
        // 読取→判断→書込→検証→通知までを共通ロック内で完了させる。
        val done = controller.toggle({ isLocked }) { unlockRequired = true }
        // 解除を取り消した・解除できなかった場合、続きは呼ばれず、オンにしない。
        if (unlockRequired) unlockAndRun { enableUnlocked(tap) }
        else if (!done) openApp()
        renderTileState()
    }

    private fun enableUnlocked(tap: Int) {
        val controller = (application as CameraSoundAssistApp).manualAssistController
        // 途中で再びロックされた場合はオンにせず、解除も繰り返し求めない。
        afterUnlockRequests.run(
            tap = tap,
            isLocked = { isLocked },
            enable = { controller.enableFromTile({ isLocked }) },
            openApp = ::openApp,
            onFinished = ::renderTileState,
        )
    }

    private fun openApp() {
        // 断った理由と直し方が出るホームを開く。
        val pendingIntent = PendingIntent.getActivity(
            this, OPEN_APP_REQUEST_CODE, MainActivity.homeIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        startActivityAndCollapse(pendingIntent)
    }

    private fun renderTileState() {
        val app = application as CameraSoundAssistApp
        val tile = qsTile ?: return
        val assist = app.manualAssistController.state.value
        val appearance = tileAppearance(
            connection = app.shizukuGateway.connectionState.value,
            forceUseState = assist.forceUseState,
            isBusy = assist.isBusy,
            silentOrVibrate = getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL,
        )
        TileTapTarget(this).remember(appearance)
        tile.icon = Icon.createWithResource(this, appearance.iconRes)
        tile.label = getString(R.string.tile_placed_label)
        tile.contentDescription = appearance.contentDescription(resources)
        tile.state = appearance.state
        tile.subtitle = appearance.shownSubtitleRes?.let(::getString)
        tile.updateTile()
    }

    private companion object {
        const val OPEN_APP_REQUEST_CODE = 2003
    }
}
