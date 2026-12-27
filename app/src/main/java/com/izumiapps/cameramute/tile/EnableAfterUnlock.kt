package com.izumiapps.cameramute.tile

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val UNLOCK_WAIT_MILLIS = 3_000L
private const val UNLOCK_POLL_MILLIS = 100L

/**
 * ロック解除後のオン。解除の通知は、[isLocked] がまだtrueのうちに届くことがある（Find X10で確認。約400ms後に外れた）ため、
 * 外れるのを待ってから [enable] する。待っても外れなければオンにせず、[enable] が断った場合と同じく [openApp] する。
 */
internal suspend fun enableAfterUnlock(
    isLocked: () -> Boolean,
    enable: suspend () -> Boolean,
    openApp: () -> Unit,
) {
    var waited = 0L
    while (isLocked() && waited < UNLOCK_WAIT_MILLIS) {
        delay(UNLOCK_POLL_MILLIS)
        waited += UNLOCK_POLL_MILLIS
    }
    if (isLocked() || !enable()) openApp()
}

/** ロック解除後のオン予約。後のタップがあれば、解除の通知が遅れて届いても古い予約は実行しない。メインスレッド専用。 */
internal class AfterUnlockRequests(private val scope: CoroutineScope) {
    private var latestTap = 0
    private var waiting: Job? = null
    private var handling: Job? = null

    /**
     * タップを受け付けて [handle] を実行する。前のタップの処理中なら何もしない。
     * 受け付けないタップで番号を進めると、前のタップの解除予約まで無効になる。
     */
    fun tap(handle: suspend (tap: Int) -> Unit) {
        if (handling?.isActive == true) return
        val tap = newTap()
        handling = scope.launch { handle(tap) }
    }

    /** @return このタップの番号。解除の通知を受けたら [run] に渡す。 */
    fun newTap(): Int {
        waiting?.cancel()
        return ++latestTap
    }

    fun run(
        tap: Int,
        isLocked: () -> Boolean,
        enable: suspend () -> Boolean,
        openApp: () -> Unit,
        onFinished: () -> Unit,
    ) {
        if (tap != latestTap) return
        // 待たずに進む場合も取り消し対象から外せるよう、登録してから開始する。
        val job = scope.launch(start = CoroutineStart.LAZY) {
            enableAfterUnlock(isLocked, {
                // 書き込みを始めた後は、次のタップで取り消さない（重ねたタップはcontroller側で無視する）。
                waiting = null
                enable()
            }, openApp)
            onFinished()
        }
        waiting = job
        job.start()
    }
}
