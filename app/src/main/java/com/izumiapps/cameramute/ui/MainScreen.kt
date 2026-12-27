package com.izumiapps.cameramute.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.device.VerifiedDevices

/** 画面の行き先。ホームから1段だけ進み、戻るでホームへ帰る。 */
enum class MainDestination { HOME, NOTES, SUPPORT, ABOUT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    uiState: MainUiState,
    onEnableAssist: () -> Boolean,
    onRestoreGenuine: () -> Boolean,
    onRefresh: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenShizuku: () -> Unit,
    onAcceptSafety: () -> Unit,
    onOpenSoundSettings: () -> Unit = {},
    initialDestination: MainDestination = MainDestination.HOME,
    showHomeRequested: Boolean = false,
    onShowHomeHandled: () -> Unit = {},
) {
    var destination by rememberSaveable { mutableStateOf(initialDestination) }
    // 画面ごとにスクロール位置を分け、ホームへ戻ったときは元の位置に戻す。
    val homeScroll = rememberScrollState()
    var showShizukuHelp by rememberSaveable { mutableStateOf(false) }
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    var showCompatibilityHelp by rememberSaveable { mutableStateOf(false) }
    var showOpenSourceLicenses by rememberSaveable { mutableStateOf(false) }
    // タイルから開かれたら、理由と次の操作があるホームの先頭を出す。案内のダイアログも閉じる。
    LaunchedEffect(showHomeRequested) {
        if (!showHomeRequested) return@LaunchedEffect
        showShizukuHelp = false
        showPrivacy = false
        showCompatibilityHelp = false
        showOpenSourceLicenses = false
        destination = MainDestination.HOME
        homeScroll.scrollTo(0)
        onShowHomeHandled()
    }
    // 注意事項の確認後は無音補助の準備に進むため、次の手順があるホームへ。
    // 同意を保存できなかった場合（確認中に接続が切れたなど）は、元の画面のままにする。
    var homeAfterConsent by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.consentAccepted) {
        if (homeAfterConsent && uiState.consentAccepted) {
            homeAfterConsent = false
            destination = MainDestination.HOME
            homeScroll.scrollTo(0)
        }
    }

    BackHandler(enabled = destination != MainDestination.HOME) { destination = MainDestination.HOME }
    var safetyDeferred by rememberSaveable(uiState.deviceModel, uiState.deviceDisplay) { mutableStateOf(false) }
    val needsSafety = !uiState.consentAccepted && uiState.primaryStatus() == PrimaryStatus.GENUINE
    val anotherDialogOpen = showShizukuHelp || showPrivacy || showCompatibilityHelp ||
        showOpenSourceLicenses
    if (needsSafety && !safetyDeferred && !anotherDialogOpen) {
        SafetyConsentDialog(
            uiState = uiState,
            onAccept = { homeAfterConsent = true; onAcceptSafety() },
            onLater = { safetyDeferred = true },
        )
    }

    val homeActions = HomeActions(
        onEnable = onEnableAssist,
        onRestore = onRestoreGenuine,
        onRefresh = onRefresh,
        onReviewSafety = { safetyDeferred = false },
        onAllowNotifications = onRequestNotificationPermission,
        onOpenNotificationSettings = onOpenNotificationSettings,
        onOpenSoundSettings = onOpenSoundSettings,
        onOpenShizuku = onOpenShizuku,
        onAllowShizuku = onRequestShizukuPermission,
        onShowShizukuHelp = { showShizukuHelp = true },
        onNavigate = { destination = it },
        onShowCompatibility = { showCompatibilityHelp = true },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(destination.title()),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (destination != MainDestination.HOME) {
                        IconButton(onClick = { destination = MainDestination.HOME }, modifier = Modifier.testTag("navigate-back")) {
                            Icon(AppIcons.Back, contentDescription = stringResource(R.string.menu_back))
                        }
                    }
                },
            )
        }
    ) { padding ->
        if (showShizukuHelp) {
            ShizukuHelpDialog(onDismiss = { showShizukuHelp = false })
        }
        if (showOpenSourceLicenses) {
            OpenSourceLicensesDialog(onDismiss = { showOpenSourceLicenses = false })
        }
        if (showCompatibilityHelp) {
            CompatibilityDialog(onDismiss = { showCompatibilityHelp = false })
        }
        if (showPrivacy) {
            PrivacyPolicyDialog(onDismiss = { showPrivacy = false })
        }

        // 準備が終わって主操作（無音補助をオン・純正状態に戻す）が新しく出たら、スクロール位置に関わらず先頭を見せる。
        // 状態の読み直し中（CHECKING）は数えず、落ち着いた段階が変わったときだけ動かす。
        val stage = uiState.homeStage()
        var settledStage by rememberSaveable { mutableStateOf<HomeStage?>(null) }
        LaunchedEffect(stage) {
            if (stage == HomeStage.CHECKING) return@LaunchedEffect
            val previous = settledStage
            settledStage = stage
            if (previous != null && previous != stage && (stage == HomeStage.READY || stage == HomeStage.ACTIVE)) {
                homeScroll.scrollTo(0)
            }
        }
        val banner = detailBannerMessage(destination, uiState)
        key(destination) {
            val scroll = if (destination == MainDestination.HOME) homeScroll else rememberScrollState()
            Column(Modifier.padding(padding).fillMaxSize()) {
                if (banner != null) {
                    ActiveBanner(banner, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scroll)
                        .padding(16.dp)
                        .testTag("screen-${destination.name.lowercase()}"),
                ) {
                    when (destination) {
                        MainDestination.HOME -> HomeContent(uiState, homeActions)
                        MainDestination.NOTES -> NotesContent(uiState)
                        MainDestination.ABOUT -> AboutContent()
                        MainDestination.SUPPORT -> SupportContent(
                            onShizukuHelp = { showShizukuHelp = true },
                            onPrivacy = { showPrivacy = true },
                            onOpenSourceLicenses = { showOpenSourceLicenses = true },
                        )
                    }
                }
            }
        }
    }
}

/** 利用前の注意事項。同意だけでは音設定を変えない。「あとで」で閉じても、ホームの準備の手順から読み直せる。 */
@Composable
private fun SafetyConsentDialog(uiState: MainUiState, onAccept: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.ui_safety_title)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ui_safety_intro))
                WarningSection()
                Text(stringResource(R.string.ui_safety_next_steps))
                uiState.lastMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept, enabled = !uiState.isBusy) {
                Text(stringResource(R.string.ui_action_accept_safety))
            }
        },
        dismissButton = {
            TextButton(onClick = onLater) { Text(stringResource(R.string.ui_action_later)) }
        },
    )
}

/** 対応機種と復元の案内。動作確認の記録があるOSビルドを、復元の条件と一緒に並べる。 */
@Composable
private fun CompatibilityDialog(onDismiss: () -> Unit) {
    val builds = VerifiedDevices.all.map { device ->
        stringResource(
            if (device.canRestoreWithoutRecord) R.string.ui_build_restore_without_record
            else R.string.ui_build_restore_with_record,
            device.display,
        )
    }.joinToString("\n")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_compatibility_title)) },
        text = {
            Text(
                stringResource(R.string.ui_compatibility_body, builds),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

/**
 * 詳細画面でスクロールの外に1件だけ残す案内（ホームには出さない）。
 * 現在値が分かれば、未確認の案内よりも優先する。
 */
@Composable
private fun detailBannerMessage(destination: MainDestination, uiState: MainUiState): Int? = when {
    destination == MainDestination.HOME -> null
    uiState.primaryStatus() == PrimaryStatus.MUTE_ASSIST_ACTIVE -> R.string.home_active_banner
    uiState.restorePending && uiState.primaryStatus() == PrimaryStatus.UNEXPECTED_VALUE -> R.string.state_unexpected_value
    !uiState.restorePending -> null
    !uiState.isConnected() -> R.string.home_unconfirmed_banner
    uiState.isBusy -> R.string.home_checking
    uiState.forceUseState == null -> R.string.home_read_unconfirmed_banner
    else -> null
}

/** 無音補助中の案内と、状態を確認できなくなったときの再確認方法を示す。 */
@Composable
private fun ActiveBanner(message: Int, modifier: Modifier = Modifier) {
    val tag = if (message == R.string.home_active_banner) "active-banner" else "unconfirmed-banner"
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(message),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp).testTag(tag),
        )
    }
}

private fun MainDestination.title(): Int = when (this) {
    MainDestination.HOME -> R.string.app_name
    MainDestination.NOTES -> R.string.menu_notes
    MainDestination.SUPPORT -> R.string.menu_support
    MainDestination.ABOUT -> R.string.menu_about
}
