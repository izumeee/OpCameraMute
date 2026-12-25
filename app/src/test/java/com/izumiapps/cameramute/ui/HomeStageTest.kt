package com.izumiapps.cameramute.ui

import com.izumiapps.cameramute.audiopolicy.ForceUseState
import com.izumiapps.cameramute.shizuku.ShizukuConnectionState
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStageTest {
    private val ready = MainUiState(
        shizukuState = ShizukuConnectionState.READY,
        forceUseState = ForceUseState.GenuineEnforced,
        consentAccepted = true,
        notificationPermissionGranted = true,
        silentOrVibrate = true,
    )

    @Test
    fun `setup advances one step at a time`() {
        val unprepared = ready.copy(consentAccepted = false, notificationPermissionGranted = false, silentOrVibrate = false)
        assertEquals(SetupStep.CONNECT, unprepared.copy(shizukuState = ShizukuConnectionState.NOT_AVAILABLE).currentSetupStep())
        assertEquals(SetupStep.CONSENT, unprepared.currentSetupStep())
        assertEquals(SetupStep.NOTIFICATIONS, unprepared.copy(consentAccepted = true).currentSetupStep())
        assertEquals(SetupStep.SILENT_MODE, ready.copy(silentOrVibrate = false).currentSetupStep())
        assertEquals(null, ready.currentSetupStep())
    }

    @Test
    fun `stage follows connection, preparation and the read value`() {
        assertEquals(HomeStage.READY, ready.homeStage())
        assertEquals(HomeStage.SETUP, ready.copy(shizukuState = ShizukuConnectionState.PERMISSION_DENIED).homeStage())
        assertEquals(HomeStage.SETUP, ready.copy(silentOrVibrate = false).homeStage())
        // 無音補助中は、準備が欠けていても解除の操作を優先する。
        assertEquals(
            HomeStage.ACTIVE,
            ready.copy(forceUseState = ForceUseState.MuteAssistActive, silentOrVibrate = false).homeStage(),
        )
        assertEquals(HomeStage.CHECKING, ready.copy(isBusy = true, forceUseState = null).homeStage())
        assertEquals(HomeStage.ATTENTION, ready.copy(forceUseState = null).homeStage())
        assertEquals(HomeStage.ATTENTION, ready.copy(forceUseState = ForceUseState.UnmanagedUnforced).homeStage())
    }
}
