package com.izumiapps.cameramute.assist

import android.content.res.Resources
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.audiopolicy.AudioPolicyRepository
import com.izumiapps.cameramute.audiopolicy.ForceUseState
import com.izumiapps.cameramute.audiopolicy.OperationFailure
import com.izumiapps.cameramute.audiopolicy.RepositoryResult
import com.izumiapps.cameramute.shizuku.ShizukuConnectionState
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ManualAssistState(
    val forceUseState: ForceUseState? = null,
    /** 無音補助中の観測または未解決の記録がある。復元失敗とは区別する。 */
    val restorePending: Boolean = false,
    val isBusy: Boolean = false,
    /** 実行中の操作が状態の読み直しだけか。画面は読み直しの間も復元の操作を受け付ける（復元は後に並ぶ）。 */
    val isRefreshing: Boolean = false,
    val consentAccepted: Boolean = false,
    val notificationAvailable: Boolean = false,
    val silentOrVibrate: Boolean = false,
    val lastMessage: String? = null,
    /** タイルで断った理由。アプリを開いたときの自動の再確認では消さない。 */
    val tileNotice: String? = null,
    /** 直近の音設定の操作が、接続先の補助サービスの無応答で終わったか。次に値を読めるか、別の理由で失敗するまで残す。 */
    val audioReadFailed: Boolean = false,
)

/** UI・タイル・通知の唯一の操作入口。安全条件を共通ロック内で確認する。 */
class ManualAssistController(
    private val repository: AudioPolicyRepository,
    private val safety: AssistSafetyStore,
    private val notifications: AssistNotifications,
    private val isSilentOrVibrate: () -> Boolean,
    private val resources: Resources,
) {
    private val mutex = Mutex()
    private val restoreNotificationLock = Any()
    private var verifiedRestoreGeneration = 0L

    /** タイルの操作は1件ずつ受け付ける。 */
    private val tileRequestInFlight = AtomicBoolean(false)

    /** オン・オフを実行した回数（ロック内で扱う）。 */
    private var audioRequestCount = 0L

    /** ロック解除を求めた時点の [audioRequestCount]。解除を待つ間の操作を見分ける（ロック内で扱う）。 */
    private var requestsAtUnlockRequest: Long? = null

    private val mutableState = MutableStateFlow(ManualAssistState())
    val state: StateFlow<ManualAssistState> = mutableState.asStateFlow()

    /** @param keepTileNotice 利用者の操作ではない自動の再確認では、タイルで断った理由を残す。 */
    suspend fun refresh(keepTileNotice: Boolean = false): Boolean =
        operation(refreshOnly = true, keepTileNotice = keepTileNotice) { readCurrent() != null }

    suspend fun enable(): Boolean = operation {
        when (readCurrent()) {
            ForceUseState.GenuineEnforced -> enableAfterRead()
            ForceUseState.MuteAssistActive -> reject(resources.getString(R.string.assist_already_changed))
            ForceUseState.UnmanagedUnforced -> rejectUnmanagedUnforced()
            is ForceUseState.Unexpected -> reject(resources.getString(R.string.assist_unexpected_setting))
            null -> false
        }
    }

    suspend fun restore(): Boolean = operation { restoreGenuine() }

    /**
     * 通知による冷起動ではBinder到着と共通ロックを合計2秒まで待つ。
     * 復元開始後は既存のUserService bind上限5秒と検証・通知を完了させる。
     */
    suspend fun restoreFromNotification(
        connectionState: StateFlow<ShizukuConnectionState>,
    ): Boolean {
        val requestedGeneration = synchronized(restoreNotificationLock) { verifiedRestoreGeneration }
        var completedResult: Boolean? = null
        withTimeoutOrNull(NOTIFICATION_STARTUP_TIMEOUT_MILLIS) {
            mutex.withLock {
                connectionState.first { it != ShizukuConnectionState.NOT_AVAILABLE }
                currentCoroutineContext().ensureActive()
                // NonCancellableな検証完了後に外側の期限が到来していても、結果を失わない。
                completedResult = performOperation { restoreGenuine() }
            }
        }
        return completedResult ?: run {
            synchronized(restoreNotificationLock) {
                // 待機中に別の操作が復元を確認した場合、その成功通知取消を上書きしない。
                if (verifiedRestoreGeneration == requestedGeneration) notifications.showRestoreFailed()
            }
            // ロック取得前の失敗で、進行中の別操作の画面状態を上書きしない。
            false
        }
    }

    /**
     * タイルからの切り替え。オンにする場合だけ、画面ロック中は [onUnlockRequired] を呼んで何も変えない。
     * オフ（復元）は解除を待たない。
     *
     * @return falseなら理由を [ManualAssistState.tileNotice] に残しており、呼び出し側はアプリを開く。
     */
    suspend fun toggle(
        isLocked: () -> Boolean = { false },
        onUnlockRequired: () -> Unit = {},
    ): Boolean = fromTile(enableOnly = false, isLocked, onUnlockRequired)

    /**
     * ロック解除後の続き。解除を待つ間にオンになっていれば、オフへ切り替えずにそのまま終える。
     * 待つ間にオン・オフしていれば、そちらが後の意思なので何もしない。
     */
    suspend fun enableFromTile(
        isLocked: () -> Boolean = { false },
        onUnlockRequired: () -> Unit = {},
    ): Boolean = fromTile(enableOnly = true, isLocked, onUnlockRequired)

    private suspend fun fromTile(
        enableOnly: Boolean,
        isLocked: () -> Boolean,
        onUnlockRequired: () -> Unit,
    ): Boolean {
        // 処理中の連打は受け付けない（後から並んだ操作が、オンにした直後にオフへ戻さないように）。
        if (!tileRequestInFlight.compareAndSet(false, true)) return true
        return try {
            mutex.withLock {
                // 取り消された予約は、表示中の理由にも触れずに終える。
                if (enableOnly && requestsAtUnlockRequest.let { it != null && it != audioRequestCount }) {
                    return@withLock true
                }
                val done = performOperation { tileStep(enableOnly, isLocked, onUnlockRequired) }
                if (!done) mutableState.update { it.copy(tileNotice = it.lastMessage) }
                done
            }
        } finally {
            tileRequestInFlight.set(false)
        }
    }

    private suspend fun tileStep(
        enableOnly: Boolean,
        isLocked: () -> Boolean,
        onUnlockRequired: () -> Unit,
    ): Boolean = when (readCurrent()) {
        ForceUseState.GenuineEnforced -> if (isLocked()) {
            requestsAtUnlockRequest = audioRequestCount
            onUnlockRequired()
            true
        } else enableAfterRead()
        ForceUseState.MuteAssistActive -> enableOnly || restoreGenuine()
        ForceUseState.UnmanagedUnforced -> rejectUnmanagedUnforced()
        is ForceUseState.Unexpected -> reject(resources.getString(R.string.assist_unexpected_setting))
        null -> false
    }

    /** 画面を離れたら、タイルで断った理由は役目を終える。 */
    fun dismissTileNotice() {
        mutableState.update { it.copy(tileNotice = null) }
    }

    suspend fun acceptSafety(): Boolean = operation {
        if (readCurrent() == null) return@operation false
        safety.consentAccepted = true
        true
    }

    private suspend fun enableAfterRead(): Boolean {
        if (!safety.consentAccepted) return reject(resources.getString(R.string.assist_consent_required))
        if (!notifications.canShowStatus()) return reject(resources.getString(R.string.assist_notification_permission_required))
        if (!isSilentOrVibrate()) return reject(resources.getString(R.string.assist_silent_mode_required))
        audioRequestCount += 1
        when (val result = repository.enableMuteAssist()) {
            is RepositoryResult.Failure -> {
                // setter後の読取失敗では設定が変更済みの可能性もある。無応答なら何も書き込んでいない。
                if ((result.reason as? OperationFailure.BinderError)?.noResponse != true) notifications.showRestoreFailed()
                return fail(result.reason)
            }
            is RepositoryResult.Success -> recordAudioState(result.value)
        }

        // setter開始後は呼出元のキャンセルで検証/保存/通知を中断させない。
        try {
            if (!notifications.showManualActive()) return rollbackEnable(resources.getString(R.string.assist_notification_failed))
        } catch (_: Exception) {
            return rollbackEnable(resources.getString(R.string.assist_active_notification_failed))
        }
        return true
    }

    private suspend fun rollbackEnable(reason: String): Boolean {
        val restored = restoreGenuine()
        mutableState.update { it.copy(lastMessage = if (restored) resources.getString(R.string.assist_rollback_completed, reason)
            else resources.getString(R.string.assist_rollback_unconfirmed, reason)) }
        return false
    }

    private suspend fun restoreGenuine(): Boolean {
        audioRequestCount += 1
        val result = repository.restoreGenuine()
        when (result) {
            is RepositoryResult.Failure -> {
                notifications.showRestoreFailed()
                return fail(result.reason)
            }
            is RepositoryResult.Success -> {
                recordAudioState(result.value)
                // 復元を実測できるまで、復元通知を消さない。
                clearNotificationsAfterVerifiedRestore()
                return true
            }
        }
    }

    private suspend fun readCurrent(): ForceUseState? = when (val result = repository.refreshState()) {
        is RepositoryResult.Failure -> { fail(result.reason); null }
        is RepositoryResult.Success -> {
            recordAudioState(result.value)
            when (result.value) {
                ForceUseState.GenuineEnforced -> {
                    clearNotificationsAfterVerifiedRestore()
                }
                ForceUseState.MuteAssistActive -> notifications.showManualActive()
                ForceUseState.UnmanagedUnforced -> Unit
                is ForceUseState.Unexpected -> Unit
            }
            result.value
        }
    }

    private fun recordAudioState(value: ForceUseState) {
        // タイル・通知から復元したときも、同じロック内で画面用の観測を更新する。
        // 想定外の値では観測も復元記録も消さない。表示用の保存失敗は音設定の操作に影響させない。
        if (value !is ForceUseState.Unexpected) {
            runCatching { safety.observedActive = value == ForceUseState.MuteAssistActive }
        }
        mutableState.update { state ->
            state.copy(
                forceUseState = value,
                audioReadFailed = false,
                restorePending = when (value) {
                    ForceUseState.MuteAssistActive -> true
                    // 記録なしの0だけではオンと判定しない。
                    ForceUseState.GenuineEnforced, ForceUseState.UnmanagedUnforced -> false
                    is ForceUseState.Unexpected -> state.restorePending
                },
            )
        }
    }

    private fun clearNotificationsAfterVerifiedRestore() = synchronized(restoreNotificationLock) {
        // 通知取消に失敗しても、音設定の復元を確認した事実は保持する。
        verifiedRestoreGeneration += 1
        notifications.cancelAll()
    }

    private suspend fun operation(
        refreshOnly: Boolean = false,
        keepTileNotice: Boolean = false,
        block: suspend () -> Boolean,
    ): Boolean = mutex.withLock {
        performOperation(refreshOnly, keepTileNotice, block)
    }

    private suspend fun performOperation(
        refreshOnly: Boolean = false,
        keepTileNotice: Boolean = false,
        block: suspend () -> Boolean,
    ): Boolean =
        withContext(NonCancellable) {
            mutableState.update {
                it.copy(
                    isBusy = true,
                    isRefreshing = refreshOnly,
                    forceUseState = null,
                    lastMessage = null,
                    tileNotice = it.tileNotice.takeIf { keepTileNotice },
                )
            }
            try {
                block()
            } catch (_: Exception) {
                mutableState.update { it.copy(forceUseState = null, lastMessage =
                    resources.getString(R.string.assist_operation_unconfirmed)) }
                false
            } finally {
                // 補助情報が壊れていてもbusyを残さず、次の復元操作を妨げない。
                // 未接続で起動したときも変更記録があれば案内する。同意だけでは判断しない。
                val state = mutableState.value
                val checkRecord = state.forceUseState == null || state.forceUseState is ForceUseState.Unexpected
                val restorePending = state.restorePending || (checkRecord &&
                    (repository.hasUnverifiedChange() || runCatching { safety.observedActive }.getOrDefault(false)))
                val snapshot = runCatching {
                    state.copy(
                        restorePending = restorePending,
                        isBusy = false,
                        isRefreshing = false,
                        consentAccepted = safety.consentAccepted,
                        notificationAvailable = notifications.canShowStatus(),
                        silentOrVibrate = isSilentOrVibrate(),
                    )
                }.getOrElse {
                    state.copy(
                        restorePending = restorePending,
                        isBusy = false,
                        isRefreshing = false,
                        consentAccepted = false,
                        notificationAvailable = false,
                        silentOrVibrate = false,
                        lastMessage = resources.getString(R.string.assist_safety_state_unavailable),
                    )
                }
                // 記録の確認で中断している間に画面を離れて取り下げた理由は、戻さない。
                mutableState.update { snapshot.copy(tileNotice = it.tileNotice) }
            }
        }

    private fun reject(message: String): Boolean {
        mutableState.update { it.copy(lastMessage = message) }
        return false
    }

    private fun rejectUnmanagedUnforced(): Boolean = reject(
        resources.getString(R.string.assist_unmanaged_setting),
    )

    private fun fail(reason: OperationFailure): Boolean {
        // 端末の制限では補助サービスが起動しない。音設定のAPI自体の失敗は別の原因なので含めない。
        val readFailed = reason is OperationFailure.BinderError && reason.noResponse
        mutableState.update { it.copy(forceUseState = null, audioReadFailed = readFailed) }
        return reject(when (reason) {
            OperationFailure.ShizukuNotAvailable -> resources.getString(R.string.assist_shizuku_unavailable)
            OperationFailure.UnsupportedShizukuBackend -> resources.getString(R.string.shizuku_unsupported_backend_guidance)
            OperationFailure.ShizukuPermissionDenied -> resources.getString(R.string.assist_shizuku_permission_denied)
            OperationFailure.RecoveryStateUnavailable -> resources.getString(R.string.assist_recovery_state_unavailable)
            is OperationFailure.UnexpectedCurrentValue -> resources.getString(R.string.assist_unsupported_setting)
            is OperationFailure.VerificationMismatch -> resources.getString(R.string.assist_verification_failed)
            is OperationFailure.BinderError -> resources.getString(R.string.assist_audio_operation_failed)
        })
    }

    private companion object {
        const val NOTIFICATION_STARTUP_TIMEOUT_MILLIS = 2_000L
    }

}
