package com.izumiapps.cameramute.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.izumiapps.cameramute.audiopolicy.ForceUseState
import com.izumiapps.cameramute.device.DeviceVerification
import com.izumiapps.cameramute.shizuku.ShizukuConnectionState
import com.izumiapps.cameramute.ui.theme.CameraMuteAssistTheme
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MainScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val ready = MainUiState(
        shizukuState = ShizukuConnectionState.READY,
        deviceModel = "画面テスト（模擬）",
        deviceDisplay = "実機未接続",
        forceUseState = ForceUseState.GenuineEnforced,
        consentAccepted = true,
        notificationPermissionGranted = true,
        silentOrVibrate = true,
    )

    private fun setContent(
        state: MainUiState,
        onAcceptSafety: () -> Unit = {},
        stateProvider: () -> MainUiState = { state },
        onNotification: () -> Unit = {},
        onSound: () -> Unit = {},
        onOpenShizuku: () -> Unit = {},
        onShizukuPermission: () -> Unit = {},
        onRestore: () -> Unit = {},
        onEnable: () -> Unit = {},
        onOpenNotificationSettings: () -> Unit = {},
        /** 無音補助のオン・オフの操作を受け付けるか（再描画の前に届いた重複などは受け付けない）。 */
        acceptsAssistOperation: () -> Boolean = { true },
        /** 指定すると、端末を振動させずに触覚の要求だけを記録する。 */
        haptics: HapticFeedback? = null,
    ) {
        val screen: @Composable () -> Unit = {
            CameraMuteAssistTheme {
                MainScreen(
                    uiState = stateProvider(),
                    onEnableAssist = { acceptsAssistOperation().also { if (it) onEnable() } },
                    onRestoreGenuine = { acceptsAssistOperation().also { if (it) onRestore() } },
                    onRefresh = {},
                    onOpenSoundSettings = onSound,
                    onRequestShizukuPermission = onShizukuPermission, onRequestNotificationPermission = onNotification,
                    onOpenNotificationSettings = onOpenNotificationSettings, onOpenShizuku = onOpenShizuku,
                    onAcceptSafety = onAcceptSafety,
                )
            }
        }
        composeRule.setContent {
            if (haptics == null) screen() else CompositionLocalProvider(LocalHapticFeedback provides haptics, content = screen)
        }
    }

    private class RecordingHaptics : HapticFeedback {
        val performed = mutableListOf<HapticFeedbackType>()

        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            performed += hapticFeedbackType
        }
    }

    /** ホームのメニューから各画面を開く。 */
    private fun open(menuTag: String) {
        composeRule.onNodeWithTag(menuTag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun openPrivacy() {
        open("menu-support")
        composeRule.onNodeWithText("プライバシーポリシー").performClick()
    }

    // 画面確認用。模擬状態であり、対応実機のE2E証拠ではない。
    private fun saveScreenshot(name: String) {
        composeRule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "ui-review")
        check(directory.mkdirs() || directory.isDirectory)
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) {
            "画面画像を取得できません"
        }
        try {
            File(directory, name).outputStream().use {
                check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)) {
                    "画面画像をPNGに保存できません"
                }
            }
        } finally {
            screenshot.recycle()
        }
    }

    private fun assertDialogFontScale(expected: Float) {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText("閉じる", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                assertTrue(action(layouts))
            }
        assertEquals(1, layouts.size)
        assertEquals(expected, layouts.single().layoutInput.density.fontScale, 0.001f)
    }

    // Dialogは別Windowのため、専用エミュレーター側で設定した実際の倍率を検証する。
    // このテスト自体は端末の設定を変更しない。
    private fun expectedFontScale(): Float {
        val scale = InstrumentationRegistry.getArguments().getString("expectedFontScale")?.toFloat()
            ?: InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.fontScale
        require(scale.isFinite() && scale > 0f) { "expectedFontScale must be finite and positive" }
        return scale
    }

    @Test fun sourcePublishedVersion_showsAppTitle() {
        setContent(ready)
        val title = composeRule.onNodeWithText("オポミューター")
        title.assertExists()
        // 文字を拡大した専用エミュレーターでは省略を許容し、標準倍率ではアプリ名が省略されないことを確認する。
        if (expectedFontScale() <= 1f) {
            val layouts = mutableListOf<TextLayoutResult>()
            title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                assertTrue(action(layouts))
            }
            val layout = layouts.single()
            assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
        }
    }

    @Test fun readyState_offersOnlyTheAssistSwitch() {
        setContent(ready)
        val card = composeRule.onNodeWithTag("home-assist").assertIsOff().assertIsEnabled()
        assertEquals("無音補助をオン", card.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        composeRule.onNodeWithText("純正状態に戻す").assertDoesNotExist()
        composeRule.onNodeWithTag("home-setup").assertDoesNotExist()
        saveScreenshot("simulated-ready.png")
    }

    @Test fun assistSwitch_keepsItsSizeAndPosition_throughEveryState() {
        var state by mutableStateOf(ready)
        var enables = 0
        var restores = 0
        val active = ready.copy(forceUseState = ForceUseState.MuteAssistActive, restorePending = true)
        setContent(ready, stateProvider = { state },
            onEnable = { enables++; state = ready.copy(isBusy = true, forceUseState = null) },
            onRestore = { restores++; state = active.copy(isBusy = true, restoringGenuine = true, forceUseState = null) })
        val card = composeRule.onNodeWithTag("home-assist")
        val track = composeRule.onNodeWithTag("assist-track", useUnmergedTree = true)
        val bounds = card.getUnclippedBoundsInRoot()
        val trackBounds = track.getUnclippedBoundsInRoot()

        card.performTouchInput { click() }
        card.assertIsNotEnabled()
        assertEquals(bounds, card.getUnclippedBoundsInRoot())
        card.performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(1, enables); state = active }

        card.assertIsOn().assertIsEnabled()
        // オンの間は下に注意が増えてもよいが、スイッチそのものの位置は動かさない。
        assertEquals(trackBounds, track.getUnclippedBoundsInRoot())
        assertEquals("純正状態に戻す", card.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        saveScreenshot("simulated-active.png")
        card.performTouchInput { click() }
        card.assertIsNotEnabled()
        assertEquals(trackBounds, track.getUnclippedBoundsInRoot())
        composeRule.runOnIdle { assertEquals(1, restores); state = ready }
        card.assertIsOff()
        assertEquals(bounds, card.getUnclippedBoundsInRoot())
    }

    @Test fun assistSwitch_answersOnlyAcceptedOperationsWithTheSameHaptic() {
        var state by mutableStateOf(ready)
        var accepts = false
        val haptics = RecordingHaptics()
        val active = ready.copy(forceUseState = ForceUseState.MuteAssistActive)
        setContent(ready, stateProvider = { state }, haptics = haptics, acceptsAssistOperation = { accepts })
        val card = composeRule.onNodeWithTag("home-assist")

        card.performTouchInput { click() }
        composeRule.runOnIdle { assertTrue(haptics.performed.isEmpty()); accepts = true }
        card.performTouchInput { click() }
        composeRule.runOnIdle {
            assertEquals(listOf(HapticFeedbackType.ToggleOn), haptics.performed)
            state = active
        }
        card.performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(List(2) { HapticFeedbackType.ToggleOn }, haptics.performed) }
    }

    @Test fun activeHome_showsRestoreCautions_withoutTogglingAssist() {
        var toggles = 0
        var sound = 0
        var settings = 0
        setContent(ready.copy(forceUseState = ForceUseState.MuteAssistActive, silentOrVibrate = false,
            notificationPermissionGranted = false), onEnable = { toggles++ }, onRestore = { toggles++ },
            onSound = { sound++ }, onOpenNotificationSettings = { settings++ })
        composeRule.onNodeWithText("自動では解除されません。", substring = true).assertExists()
        composeRule.onNodeWithText("無音補助がオンの間は、Shizukuを停止しないでください。").assertExists()
        composeRule.onNodeWithTag("active-ringer-normal").assertExists()
        composeRule.onNodeWithText("状態通知がオフのため、通知からは戻せません。").assertExists()
        composeRule.onNodeWithText("音の設定を開く").performScrollTo().performClick()
        composeRule.onNodeWithText("通知設定を開く").performScrollTo().performClick()
        composeRule.runOnIdle {
            assertEquals(1, sound)
            assertEquals(1, settings)
            assertEquals(0, toggles)
        }
    }

    @Test fun disconnected_offersShizuku_asTheCurrentStep() {
        var opened = false
        setContent(ready.copy(shizukuState = ShizukuConnectionState.NOT_AVAILABLE), onOpenShizuku = { opened = true })
        composeRule.onNodeWithTag("home-setup").assertExists()
        composeRule.onNodeWithTag("home-assist").assertDoesNotExist()
        composeRule.onNodeWithTag("setup-state-unknown").assertDoesNotExist()
        composeRule.onNodeWithText("Shizukuアプリを開く").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(opened) }
        saveScreenshot("simulated-setup-disconnected.png")
    }

    @Test fun disconnectedWithPendingRestore_keepsTheRestoreInstruction() {
        setContent(ready.copy(shizukuState = ShizukuConnectionState.NOT_AVAILABLE, restorePending = true))
        composeRule.onNodeWithTag("setup-state-unknown").assertExists()
        open("menu-notes")
        composeRule.onNodeWithTag("unconfirmed-banner").assertIsDisplayed()
    }

    @Test fun detailScreens_keepTheActiveWarning() {
        setContent(ready.copy(forceUseState = ForceUseState.MuteAssistActive))
        listOf("menu-notes", "menu-support", "menu-about").forEach { tag ->
            open(tag)
            composeRule.onNodeWithTag("active-banner").assertIsDisplayed()
            composeRule.onNodeWithTag("navigate-back").performClick()
            composeRule.onNodeWithTag("screen-home").assertExists()
        }
    }

    @Test fun permissionDenied_offersPermission() {
        var requested = false
        setContent(ready.copy(shizukuState = ShizukuConnectionState.PERMISSION_DENIED),
            onShizukuPermission = { requested = true })
        composeRule.onNodeWithText("Shizukuの権限を許可").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(requested) }
    }

    @Test fun rootBackend_explainsRestartMethod_andHidesPermission() {
        var opened = false
        setContent(ready.copy(shizukuState = ShizukuConnectionState.UNSUPPORTED_BACKEND,
            forceUseState = ForceUseState.MuteAssistActive, consentAccepted = false), onOpenShizuku = { opened = true })
        composeRule.onNodeWithText("ワイヤレスデバッグまたはADBで起動し直してください。", substring = true)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Shizukuの権限を許可").assertDoesNotExist()
        composeRule.onNodeWithText("Shizuku連携完了").assertDoesNotExist()
        composeRule.onNodeWithTag("home-assist").assertDoesNotExist()
        composeRule.onNodeWithText("Shizukuアプリを開く").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(opened) }
    }

    @Test fun unexpectedValueWithPendingRestore_saysRestoreIsUnconfirmed() {
        setContent(ready.copy(forceUseState = ForceUseState.Unexpected(7), restorePending = true))
        composeRule.onNodeWithTag("home-restore-unconfirmed").assertExists()
        composeRule.onNodeWithTag("home-assist").assertDoesNotExist()
    }

    @Test fun consentButton_isDisabledUntilTheSettingIsRead() {
        setContent(ready.copy(consentAccepted = false, forceUseState = null, isBusy = true))
        composeRule.onNodeWithText("注意事項を読む").assertIsNotEnabled()
    }

    @Test fun help_isAvailableFromSetupAndSupport() {
        setContent(ready)
        open("menu-support")
        composeRule.onNodeWithText("Shizukuの準備方法を見る").performClick()
        composeRule.onNodeWithText("② OPPOの権限制限を解除する").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("④ オポミューターに権限を許可する").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("閉じる").performClick()
        composeRule.onNodeWithText("Shizukuの準備方法").assertDoesNotExist()
    }

    @Test fun unknownState_offersSafeRestoreAttempt() {
        var restored = false
        setContent(ready.copy(forceUseState = null), onRestore = { restored = true })
        composeRule.onNodeWithTag("home-status-title").assertTextEquals("状態不明")
        composeRule.onNodeWithTag("home-assist").assertDoesNotExist()
        composeRule.onNodeWithText("純正状態に戻す").performClick()
        composeRule.runOnIdle { assertTrue(restored) }
    }

    @Test fun notes_includeManualRestore_andUnverifiedEmergencyAudio() {
        setContent(ready)
        open("menu-notes")
        composeRule.onNodeWithText("自動では元に戻りません。", substring = true).assertExists()
        composeRule.onNodeWithText("本物の緊急地震速報", substring = true).assertExists()
        composeRule.onNodeWithText("公開ソースから作成した本アプリの実際の音は未確認です。", substring = true).assertExists()
        saveScreenshot("simulated-notes.png")
    }

    @Test fun safetyConsent_appearsAfterConnection_andClosesOnlyAfterAcceptance() {
        var state by mutableStateOf(ready.copy(consentAccepted = false, shizukuState = ShizukuConnectionState.PERMISSION_DENIED))
        setContent(state, stateProvider = { state }, onAcceptSafety = { state = state.copy(consentAccepted = true) })
        composeRule.onNodeWithText("Shizuku連携完了").assertDoesNotExist()
        composeRule.runOnIdle { state = state.copy(shizukuState = ShizukuConnectionState.READY) }
        composeRule.onNodeWithText("Shizuku連携完了").assertIsDisplayed()
        composeRule.onNodeWithText("理解して次へ").performClick()
        composeRule.onNodeWithText("Shizuku連携完了").assertDoesNotExist()
        composeRule.onNodeWithTag("home-assist").assertIsEnabled()
    }

    @Test fun safetyConsent_canBeDeferredAndReopenedFromSetup() {
        setContent(ready.copy(consentAccepted = false))
        saveScreenshot("shizuku-connected-safety.png")
        composeRule.onNodeWithText("あとで").performClick()
        composeRule.onNodeWithText("Shizuku連携完了").assertDoesNotExist()
        composeRule.onNodeWithText("注意事項を読む").performScrollTo().performClick()
        composeRule.onNodeWithText("Shizuku連携完了").assertIsDisplayed()
    }

    @Test fun setupGuidance_advancesFromConsentToNotificationsAndSound() {
        var state by mutableStateOf(ready.copy(consentAccepted = false, notificationPermissionGranted = false, silentOrVibrate = false))
        var soundSettingsOpened = false
        setContent(state, stateProvider = { state },
            onAcceptSafety = { state = state.copy(consentAccepted = true) },
            onNotification = { state = state.copy(notificationPermissionGranted = true) },
            onSound = { soundSettingsOpened = true })
        composeRule.onNodeWithText("理解して次へ").performClick()
        composeRule.onNodeWithText("通知を許可する").performScrollTo().performClick()
        composeRule.onNodeWithText("通常モードのままでは無音にできません。", substring = true).assertExists()
        composeRule.onNodeWithText("音の設定を開く").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(soundSettingsOpened) }
        composeRule.onNodeWithTag("home-assist").assertDoesNotExist()
        saveScreenshot("simulated-setup-normal-ringer.png")
        composeRule.runOnIdle { state = state.copy(silentOrVibrate = true) }
        composeRule.onNodeWithTag("home-assist").assertIsOff().assertIsEnabled()
    }

    @Test fun privacy_isAvailableBeforeShizukuConnection() {
        setContent(MainUiState())
        openPrivacy()
        composeRule.onNodeWithText("イズミアプリケーション", substring = true).assertExists()
        saveScreenshot("privacy-policy-top.png")
        composeRule.onNodeWithText("6. ポリシーの変更", substring = true).performScrollTo().assertIsDisplayed()
        saveScreenshot("privacy-policy-bottom.png")
        composeRule.onNodeWithText("閉じる").performClick()
    }

    @Test fun privacy_remainsAvailableWhileBusy() {
        setContent(ready.copy(isBusy = true))
        openPrivacy()
        composeRule.onNodeWithText("6. ポリシーの変更", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("閉じる").performClick()
    }

    @Test fun privacy_keepsTheEndAndCloseReachableAtConfiguredFontScale() {
        var dismissed = false
        val expectedScale = expectedFontScale()
        composeRule.setContent {
            CameraMuteAssistTheme {
                PrivacyPolicyDialog(onDismiss = { dismissed = true })
            }
        }
        assertDialogFontScale(expectedScale)
        composeRule.onNodeWithText("6. ポリシーの変更", substring = true).performScrollTo().assertIsDisplayed()
        saveScreenshot("privacy-policy-font-scale-$expectedScale.png")
        composeRule.onNodeWithText("閉じる").assertIsDisplayed().performClick()
        assertTrue(dismissed)
    }

    @Test fun openSourceLicenses_areAvailableOfflineBeforeShizukuConnection() {
        setContent(MainUiState())
        open("menu-support")
        composeRule.onNodeWithText("オープンソースライセンス").performClick()
        composeRule.onNodeWithText("Noto Sans JP").assertExists()
        composeRule.onNodeWithText("Shizuku API / Provider").assertExists()
        composeRule.onNodeWithText("Copyright (c) 2021 RikkaW", substring = true).assertExists()
        composeRule.onNodeWithText("AndroidX / Kotlin / kotlinx").assertExists()
        composeRule.onNodeWithText("閉じる").performClick()
        composeRule.onNodeWithText("Noto Sans JP").assertDoesNotExist()
    }

    @Test fun unverified_showsDeviceNotice_andCanEnable() {
        setContent(ready.copy(deviceVerification = DeviceVerification.UNVERIFIED))
        composeRule.onNodeWithText("この機種／Androidバージョンは未検証です").assertExists()
        composeRule.onNodeWithTag("home-assist").assertIsOff().assertIsEnabled()
    }

    @Test fun unverified_zeroWithoutRecord_explainsRebootWithoutClaimingAppIsActive() {
        setContent(ready.copy(deviceVerification = DeviceVerification.UNVERIFIED, forceUseState = ForceUseState.UnmanagedUnforced))
        composeRule.onNodeWithText("変更前の音設定の記録がありません").assertExists()
        composeRule.onNodeWithTag("home-assist").assertDoesNotExist()
        composeRule.onNodeWithText("純正状態に戻す").assertDoesNotExist()
        composeRule.onNodeWithText("端末を再起動してください。", substring = true).assertExists()
        composeRule.onNodeWithText("元に戻っていないことがあります。", substring = true).assertExists()
        saveScreenshot("simulated-unverified-no-original.png")
    }

    @Test fun compatibilityHelp_separatesTestedDeviceFromUnverifiedCandidates() {
        setContent(ready.copy(deviceVerification = DeviceVerification.UNVERIFIED))
        composeRule.onNodeWithTag("menu-compatibility").performScrollTo().performClick()
        composeRule.onNodeWithText("Android 15以降で利用できます", substring = true).assertExists()
        composeRule.onNodeWithText("CPH2797_16.0.10.501(EX01)（記録なしで標準値へ復元可）", substring = true).assertExists()
        composeRule.onNodeWithText("CPH2797_17.0.1.200(EX01)（復元には変更前の記録が必要）", substring = true).assertExists()
        composeRule.onNodeWithText("A501OP_16.0.5.1001(EX01)（記録なしで標準値へ復元可）", substring = true).assertExists()
        composeRule.onNodeWithText("CPH2911_17.0.1.201(EX01)（記録なしで標準値へ復元可）", substring = true).assertExists()
        composeRule.onNodeWithText("CPH2911_17.0.2.302(EX01)（記録なしで標準値へ復元可）", substring = true).assertExists()
        composeRule.onNodeWithText("公開ソースから作成した本アプリの実際の音は未確認です。利用者自身で無音補助中と復元後の音を確認してください。", substring = true).assertExists()
        saveScreenshot("simulated-compatibility-help.png")
    }

    @Test fun unreadableShizuku_showsGuide_andOpensHelp() {
        setContent(ready.copy(forceUseState = null, audioReadFailed = true,
            lastMessage = "音設定の取得・変更に失敗しました。Shizukuを確認し、状態を再取得してください。"))
        composeRule.onNodeWithTag("shizuku-unreadable-guide")
            .assertTextEquals("再確認しても読めない場合は、「Shizukuの準備方法を見る」の②の設定をして、Shizukuを起動し直してください。")
        composeRule.onNodeWithTag("home-message").assertTextEquals("音設定の取得・変更に失敗しました。")
        composeRule.onNodeWithText("音設定を取得できていません。", substring = true).assertExists()
        saveScreenshot("find-x10-unreadable-home.png")
        composeRule.onNodeWithText("Shizukuの準備方法を見る").performScrollTo().performClick()
        composeRule.onNodeWithText("Find X10の例", substring = true).assertExists()
        saveScreenshot("find-x10-help-top.png")
        composeRule.onNodeWithText("④ オポミューターに権限を許可する").performScrollTo()
        saveScreenshot("find-x10-help-bottom.png")
    }

    private val sameModelNotice =
        "同じ機種・Androidバージョンで確認記録があります（このビルドでは未確認）。写真・動画の音と、復元後の音を確かめてください。"

    @Test fun verification_exactBuild_showsNoHomeNotice_andKeepsRecordInNotes() {
        setContent(ready)
        composeRule.onNodeWithText("このビルドでは未確認", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Androidバージョンは未検証です", substring = true).assertDoesNotExist()
        saveScreenshot("verification-1-exact-home.png")
        open("menu-notes")
        composeRule.onNodeWithText("Play版の同じ音設定方式での確認実績", substring = true).performScrollTo().assertIsDisplayed()
        saveScreenshot("verification-1-exact-notes.png")
    }

    @Test fun verification_sameModelAndroid_showsSmallNotice_notTheUnverifiedCard() {
        setContent(ready.copy(deviceVerification = DeviceVerification.SAME_MODEL_ANDROID))
        composeRule.onNodeWithText(sameModelNotice).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Androidバージョンは未検証です", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("緊急音やアラームを必要とする場面", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("home-assist").assertIsOff().assertIsEnabled()
        saveScreenshot("verification-2-same-model-home.png")
        open("menu-notes")
        composeRule.onNodeWithText(sameModelNotice).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Androidバージョンは未検証です", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("緊急音やアラームを必要とする場面", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Play版の同じ音設定方式での確認実績", substring = true).assertDoesNotExist()
        saveScreenshot("verification-2-same-model-notes.png")
    }

    @Test fun verification_unverified_showsWarningOnHomeAndNotes() {
        setContent(ready.copy(deviceVerification = DeviceVerification.UNVERIFIED))
        composeRule.onNodeWithText("この機種／Androidバージョンは未検証です").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("このビルドでは未確認", substring = true).assertDoesNotExist()
        saveScreenshot("verification-3-unverified-home.png")
        open("menu-notes")
        composeRule.onNodeWithText("Find X9日本版（Android 16・17）", substring = true).performScrollTo().assertIsDisplayed()
        saveScreenshot("verification-3-unverified-notes.png")
    }
}
