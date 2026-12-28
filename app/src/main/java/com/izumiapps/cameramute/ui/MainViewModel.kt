package com.izumiapps.cameramute.ui

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.izumiapps.cameramute.CameraSoundAssistApp
import com.izumiapps.cameramute.assist.ManualAssistController
import com.izumiapps.cameramute.device.DeviceGuard
import com.izumiapps.cameramute.shizuku.ShizukuConnectionState
import com.izumiapps.cameramute.shizuku.ShizukuGateway
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(
    private val controller: ManualAssistController,
    private val shizukuGateway: ShizukuGateway,
    private val deviceGuard: DeviceGuard,
) : ViewModel() {
    private val pendingAssistOperations = AtomicInteger(0)
    private var restoringGenuine = false

    /** 処理待ちのうち、状態の読み直しだけのもの。読み直しの間も復元の操作は受け付ける。 */
    private val pendingRefreshes = AtomicInteger(0)
    private val mutableState = MutableStateFlow(buildUiState())
    val uiState = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            controller.state.collect { publishCurrentState() }
        }
        viewModelScope.launch {
            shizukuGateway.connectionState.collect {
                if (it == ShizukuConnectionState.READY) {
                    autoRefresh()
                } else {
                    publishCurrentState()
                }
            }
        }
    }

    fun refresh() = runAssistOperation(refreshOnly = true) { controller.refresh() }

    /** 起動・画面復帰・接続時の再確認。タイルで断った理由は残す。 */
    fun autoRefresh() = runAssistOperation(refreshOnly = true) { controller.refresh(keepTileNotice = true) }

    fun dismissTileNotice() = controller.dismissTileNotice()

    /**
     * 再描画の前に同じタップが届いても、音設定の操作を重ねて予約しない。
     *
     * @return 操作を受け付けたか。
     */
    @MainThread
    fun enableAssist(): Boolean {
        // 再描画前の古いオフ表示から届いた操作は、最新状態で受け付けられないなら触覚も返さない。
        if (!uiState.value.canEnable()) return false
        runAssistOperation { controller.enable() }
        return true
    }

    /** @return 操作を受け付けたか。 */
    @MainThread
    fun restoreGenuine(): Boolean {
        // 自動再確認の直前まで表示されていた復元操作は、読み取りと同じロックで順番に実行する。
        val state = uiState.value
        if (state.isBusy && !state.onlyRefreshing) return false
        // 読み直し中でも、接続が切れた後に届いた古い表示からの操作は受け付けない。
        if (shizukuGateway.connectionState.value != ShizukuConnectionState.READY) return false
        // 復元が終わったあとの古いオン表示からの操作は受け付けない。読み直し中の復元だけは例外にする。
        if (!state.onlyRefreshing && !state.canRestore()) return false
        restoringGenuine = true
        runAssistOperation {
            try {
                controller.restore()
            } finally {
                restoringGenuine = false
            }
        }
        return true
    }
    fun acceptSafety() = runAssistOperation { controller.acceptSafety() }
    fun requestShizukuPermission() { shizukuGateway.requestPermission(42) }

    private fun runAssistOperation(refreshOnly: Boolean = false, block: suspend () -> Unit) {
        if (refreshOnly) pendingRefreshes.incrementAndGet()
        pendingAssistOperations.incrementAndGet()
        publishCurrentState()
        viewModelScope.launch {
            try {
                block()
            } finally {
                pendingAssistOperations.decrementAndGet()
                if (refreshOnly) pendingRefreshes.decrementAndGet()
                publishCurrentState()
            }
        }
    }

    /** 各Flowの最新値を読み直し、遅れて届いた古いcombine結果をUIへ出さない。 */
    private fun publishCurrentState() {
        mutableState.value = buildUiState()
    }

    private fun buildUiState(): MainUiState {
        val assist = controller.state.value
        val connection = shizukuGateway.connectionState.value
        val pendingOperations = pendingAssistOperations.get()
        val assistBusy = pendingOperations > 0 || assist.isBusy
        return MainUiState(
            shizukuState = connection,
            deviceVerification = deviceGuard.verification,
            deviceModel = deviceGuard.current.model,
            deviceDisplay = deviceGuard.current.display,
            forceUseState = assist.forceUseState.takeIf {
                connection == ShizukuConnectionState.READY && !assistBusy
            },
            isBusy = assistBusy,
            restoringGenuine = restoringGenuine,
            // 画面からの処理待ちが読み直しだけで、共通の操作もタイル・通知からの有効化・復元などを実行していないとき。
            onlyRefreshing = assistBusy && pendingOperations == pendingRefreshes.get() &&
                (!assist.isBusy || assist.isRefreshing),
            restorePending = assist.restorePending,
            notificationPermissionGranted = assist.notificationAvailable,
            consentAccepted = assist.consentAccepted,
            silentOrVibrate = assist.silentOrVibrate,
            audioReadFailed = assist.audioReadFailed,
            lastMessage = (assist.lastMessage ?: assist.tileNotice).takeUnless { assistBusy },
        )
    }

    companion object {
        fun factory(app: CameraSoundAssistApp): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                MainViewModel(
                    app.manualAssistController,
                    app.shizukuGateway,
                    app.deviceGuard,
                )
            }
        }
    }
}
