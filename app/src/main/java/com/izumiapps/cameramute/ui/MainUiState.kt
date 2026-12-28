package com.izumiapps.cameramute.ui

import com.izumiapps.cameramute.audiopolicy.ForceUseState
import com.izumiapps.cameramute.device.DeviceVerification
import com.izumiapps.cameramute.shizuku.ShizukuConnectionState

data class MainUiState(
    val shizukuState: ShizukuConnectionState = ShizukuConnectionState.NOT_AVAILABLE,
    val deviceVerification: DeviceVerification = DeviceVerification.EXACT_BUILD,
    val deviceModel: String = "",
    val deviceDisplay: String = "",
    val forceUseState: ForceUseState? = null,
    val isBusy: Boolean = false,
    /** ホームからの復元が完了するまでは、通知や着信モードの再設定よりも進捗表示を優先する。 */
    val restoringGenuine: Boolean = false,
    /** 処理中の内容が状態の読み直しだけ（画面の処理待ちも、共通の操作も）。 */
    val onlyRefreshing: Boolean = false,
    /** 無音補助中の観測または未解決の記録がある。復元失敗とは区別する。 */
    val restorePending: Boolean = false,
    val notificationPermissionGranted: Boolean = false,
    val consentAccepted: Boolean = false,
    val silentOrVibrate: Boolean = false,
    val lastMessage: String? = null,
    val audioReadFailed: Boolean = false,
)

enum class EnableStep {
    CHECKING, CONNECT_SHIZUKU, ALLOW_SHIZUKU, CHANGE_SHIZUKU_BACKEND, READ_STATE,
    RESTORE, UNMANAGED, UNEXPECTED, CONSENT, NOTIFICATIONS,
    SILENT_MODE, READY,
}

/** ボタンの有効条件と次の操作案内を同じ判定から作る。 */
fun MainUiState.enableStep(): EnableStep = when {
    isBusy -> EnableStep.CHECKING
    primaryStatus() == PrimaryStatus.SHIZUKU_DISCONNECTED -> EnableStep.CONNECT_SHIZUKU
    primaryStatus() == PrimaryStatus.SHIZUKU_PERMISSION_DENIED -> EnableStep.ALLOW_SHIZUKU
    primaryStatus() == PrimaryStatus.SHIZUKU_UNSUPPORTED_BACKEND -> EnableStep.CHANGE_SHIZUKU_BACKEND
    primaryStatus() == PrimaryStatus.UNKNOWN -> EnableStep.READ_STATE
    primaryStatus() == PrimaryStatus.MUTE_ASSIST_ACTIVE -> EnableStep.RESTORE
    primaryStatus() == PrimaryStatus.UNMANAGED_UNFORCED -> EnableStep.UNMANAGED
    primaryStatus() == PrimaryStatus.UNEXPECTED_VALUE -> EnableStep.UNEXPECTED
    !consentAccepted -> EnableStep.CONSENT
    !notificationPermissionGranted -> EnableStep.NOTIFICATIONS
    !silentOrVibrate -> EnableStep.SILENT_MODE
    else -> EnableStep.READY
}

fun MainUiState.canEnable(): Boolean = enableStep() == EnableStep.READY

fun MainUiState.canRequestShizukuPermission(): Boolean = !isBusy && shizukuState.canRequestPermission

/**
 * Shizukuに接続済みなのに音設定を読めないか。端末がadbの権限を制限したままShizukuを起動し直すと
 * この状態になるため、準備方法を案内する。
 */
fun MainUiState.showsShizukuUnreadableGuide(): Boolean =
    shizukuState == ShizukuConnectionState.READY && forceUseState == null && audioReadFailed

fun MainUiState.canRestore(): Boolean = !isBusy &&
    primaryStatus() in setOf(PrimaryStatus.MUTE_ASSIST_ACTIVE, PrimaryStatus.UNKNOWN)

/** Shizukuの接続状態と端末から取得した設定値から導く表示状態。 */
enum class PrimaryStatus {
    SHIZUKU_DISCONNECTED,
    SHIZUKU_PERMISSION_DENIED,
    SHIZUKU_UNSUPPORTED_BACKEND,
    UNKNOWN,
    GENUINE,
    MUTE_ASSIST_ACTIVE,
    UNEXPECTED_VALUE,
    UNMANAGED_UNFORCED,
}

/** Shizukuの接続状態を確認してから、実際のforce use値を表示する。 */
fun MainUiState.primaryStatus(): PrimaryStatus = when {
    shizukuState == ShizukuConnectionState.NOT_AVAILABLE -> PrimaryStatus.SHIZUKU_DISCONNECTED
    shizukuState == ShizukuConnectionState.PERMISSION_DENIED -> PrimaryStatus.SHIZUKU_PERMISSION_DENIED
    shizukuState == ShizukuConnectionState.UNSUPPORTED_BACKEND -> PrimaryStatus.SHIZUKU_UNSUPPORTED_BACKEND
    forceUseState == null -> PrimaryStatus.UNKNOWN
    forceUseState is ForceUseState.GenuineEnforced -> PrimaryStatus.GENUINE
    forceUseState is ForceUseState.MuteAssistActive -> PrimaryStatus.MUTE_ASSIST_ACTIVE
    forceUseState is ForceUseState.UnmanagedUnforced -> PrimaryStatus.UNMANAGED_UNFORCED
    else -> PrimaryStatus.UNEXPECTED_VALUE
}

/** ホームの準備の手順。上から順に進める。 */
enum class SetupStep { CONNECT, CONSENT, NOTIFICATIONS, SILENT_MODE }

fun MainUiState.isConnected(): Boolean = shizukuState == ShizukuConnectionState.READY

fun MainUiState.isSetupStepDone(step: SetupStep): Boolean = when (step) {
    SetupStep.CONNECT -> isConnected()
    SetupStep.CONSENT -> consentAccepted
    SetupStep.NOTIFICATIONS -> notificationPermissionGranted
    SetupStep.SILENT_MODE -> silentOrVibrate
}

/** 次に行う準備。すべて済んでいれば null。 */
fun MainUiState.currentSetupStep(): SetupStep? = SetupStep.entries.firstOrNull { !isSetupStepDone(it) }

/** ホーム画面の主な表示。主な操作を1つに絞って画面の上部に出すために使う。 */
enum class HomeStage {
    /** 準備の手順を進める（接続・注意事項・状態通知・サイレント）。 */
    SETUP,

    /** 状態を確認している。 */
    CHECKING,

    /** 無音補助をオンにできる。 */
    READY,

    /** 無音補助中。純正状態に戻す操作を出す。 */
    ACTIVE,

    /** 状態不明・記録なし・未対応の値など、個別の案内が必要。 */
    ATTENTION,
}

/**
 * 未接続なら、状態を読む前に接続の手順を出す。読み直しの最中は、表示を行き来させないよう
 * 状態に依らない準備（注意事項・状態通知・サイレント）が残っていれば手順を出し続ける。
 */
fun MainUiState.homeStage(): HomeStage {
    val step = currentSetupStep()
    val status = primaryStatus()
    return when {
        !isConnected() -> HomeStage.SETUP
        isBusy && restoringGenuine -> HomeStage.CHECKING
        status == PrimaryStatus.MUTE_ASSIST_ACTIVE -> HomeStage.ACTIVE
        isBusy -> if (step != null) HomeStage.SETUP else HomeStage.CHECKING
        status == PrimaryStatus.GENUINE && step != null -> HomeStage.SETUP
        canEnable() -> HomeStage.READY
        else -> HomeStage.ATTENTION
    }
}
