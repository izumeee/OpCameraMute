package com.izumiapps.cameramute.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceGuardTest {

    private val observedFindX9 = SupportedDevice(
        model = "CPH2797",
        display = "CPH2797_16.0.10.501(EX01)",
        fingerprint = "OPPO/CPH2797/OP5E8BL1:16/BP2A.250605.015/B.R4T3_JP.d15960_182c05d_17ca7dc:user/release-keys",
    )

    @Test fun `production registry verifies the physically tested Find X9 build`() {
        val guard = observedGuard(observedFindX9)
        assertTrue(guard.isVerified)
        assertTrue(guard.canRestoreWithoutRecord)
    }

    private val reportedFindX9ColorOs17 = SupportedDevice(
        model = "CPH2797",
        display = "CPH2797_17.0.1.200(EX01)",
        fingerprint = "OPPO/CPH2797/OP5E8BL1:17/CP2A.260605.016/B.R4T3_JP.2725d79-5881e-58b40:user/release-keys",
        sdkInt = 37,
    )

    @Test fun `reported Find X9 ColorOS 17 build is recognized and requires a saved original`() {
        val guard = observedGuard(reportedFindX9ColorOs17)
        assertTrue(guard.isVerified)
        assertFalse(guard.canRestoreWithoutRecord)
    }

    private val observedReno13A = SupportedDevice(
        model = "A501OP",
        display = "A501OP_16.0.5.1001(EX01)",
        fingerprint = "OPPO/A501OP/OP5EC7L1:16/BP2A.250605.015/V.R4T2.1ed97e5_552621_52974b:user/release-keys",
    )

    @Test fun `production registry verifies the physically tested Reno13 A build`() {
        val guard = observedGuard(observedReno13A)
        assertTrue(guard.isVerified)
        assertTrue(guard.canRestoreWithoutRecord)
    }

    private val observedFindX10 = SupportedDevice(
        model = "CPH2911",
        display = "CPH2911_17.0.1.201(EX01)",
        fingerprint = "OPPO/CPH2911JP/OP6659L1:17/CP2A.260605.016/C.R5T3.4591227-1ecdbb6-1ec8cd4:user/release-keys",
        sdkInt = 37,
    )

    private val observedFindX10Build302 = SupportedDevice(
        model = "CPH2911",
        display = "CPH2911_17.0.2.302(EX01)",
        fingerprint = "OPPO/CPH2911JP/OP6659L1:17/CP2A.260605.016/C.R5T3.1b9c3cb_bccac8_bb4210:user/release-keys",
        sdkInt = 37,
    )

    @Test fun `production registry verifies both physically tested Find X10 builds`() {
        for (device in listOf(observedFindX10, observedFindX10Build302)) {
            val guard = observedGuard(device)
            assertEquals(DeviceVerification.EXACT_BUILD, guard.verification)
            assertTrue(guard.canRestoreWithoutRecord)
        }
    }

    @Test fun `another Find X10 build or region never restores without a record`() {
        val next = otaGuard("CPH2911", 37, observedFindX10.fingerprint!! + "-next")
        assertEquals(DeviceVerification.SAME_MODEL_ANDROID, next.verification)
        assertFalse(next.canRestoreWithoutRecord)
        for (guard in listOf(
            otaGuard("CPH2911", 37, observedFindX10.fingerprint!!.replace("CPH2911JP", "CPH2911")),
            otaGuard("CPH2911", 36, observedFindX10.fingerprint!!),
            otaGuard("CPH2911", 37, "unknown"),
        )) {
            assertEquals(DeviceVerification.UNVERIFIED, guard.verification)
            assertFalse(guard.canRestoreWithoutRecord)
        }
    }

    @Test fun `production registry requires the exact tested model display and fingerprint`() {
        for (changed in listOf(
            observedFindX9.copy(model = "other-oppo-model"),
            observedFindX9.copy(display = "other-os-build"),
            observedFindX9.copy(fingerprint = "other-os-fingerprint"),
            observedReno13A.copy(display = "A501OP_16.0.3.501(EX01)"),
            observedReno13A.copy(fingerprint = "other-os-fingerprint"),
            reportedFindX9ColorOs17.copy(model = "CPH2798"),
            reportedFindX9ColorOs17.copy(display = "CPH2797_17.0.1.201(EX01)"),
            reportedFindX9ColorOs17.copy(fingerprint = reportedFindX9ColorOs17.fingerprint!!.replace("58b40", "58b41")),
            reportedFindX9ColorOs17.copy(sdkInt = 36),
            observedFindX10.copy(display = "CPH2911_17.0.1.202(EX01)"),
            observedFindX10.copy(sdkInt = 36),
            observedFindX10Build302.copy(fingerprint = observedFindX10.fingerprint),
        )) {
            val guard = observedGuard(changed)
            assertFalse(guard.isVerified)
            assertFalse(guard.canRestoreWithoutRecord)
        }
    }

    @Test fun `production registry rejects missing and unknown fingerprint on the tested model`() {
        for (fingerprint in listOf("", "unknown")) {
            val guard = observedGuard(observedFindX9.copy(fingerprint = fingerprint))
            assertFalse(guard.isVerified)
        }
    }

    private fun observedGuard(device: SupportedDevice) = DeviceGuard(
        currentModel = device.model,
        currentDisplay = device.display,
        currentFingerprint = device.fingerprint.orEmpty(),
        currentManufacturer = "OPPO",
        currentBrand = "OPPO",
        currentSdkInt = device.sdkInt ?: 36,
    )

    @Test fun `another build of a recorded model and Android version is only a same model record`() {
        for ((model, sdk, fingerprint) in listOf(
            Triple("CPH2797", 36, "OPPO/CPH2797/OP5E8BL1:16/BP2A.250605.015/B.R4T3_JP.next:user/release-keys"),
            Triple("CPH2797", 37, "OPPO/CPH2797/OP5E8BL1:17/CP2A.260605.016/B.R4T3_JP.next:user/release-keys"),
            // Reno13 Aの16.0.5.1303は未登録。
            Triple("A501OP", 36, "OPPO/A501OP/OP5EC7L1:16/BP2A.250605.015/V.R4T2.282ed5a-118f28-161fc3:user/release-keys"),
        )) {
            val guard = otaGuard(model, sdk, fingerprint)
            assertEquals(DeviceVerification.SAME_MODEL_ANDROID, guard.verification)
            assertFalse(guard.isVerified)
            assertFalse(guard.canRestoreWithoutRecord)
        }
    }

    @Test fun `other model Android version maker region or unknown fingerprint is unverified`() {
        val x9 = "OPPO/CPH2797/OP5E8BL1:16/BP2A.250605.015/B.R4T3_JP.next:user/release-keys"
        val reno = "OPPO/A501OP/OP5EC7L1:16/BP2A.250605.015/V.R4T2.next:user/release-keys"
        for (guard in listOf(
            otaGuard("CPH2841", 36, x9),
            otaGuard("CPH2797", 35, x9),
            otaGuard("CPH2797", 38, x9),
            otaGuard("A501OP", 35, reno),
            otaGuard("A501OP", 37, reno),
            otaGuard("A501OP", 36, reno, manufacturer = "Pixel"),
            otaGuard("CPH2797", 36, "OPPO/CPH2797/OP5E8BL1:16/BP2A.250605.015/B.R4T3.next:user/release-keys"),
            otaGuard("CPH2797", 37, "OPPO/CPH2797/OP5E8BL1:17/CP2A.260605.016/B.R4T3.next:user/release-keys"),
            otaGuard("CPH2797", 36, ""),
            otaGuard("A501OP", 36, "unknown"),
        )) {
            assertEquals(DeviceVerification.UNVERIFIED, guard.verification)
        }
    }

    @Test fun `every production record matches its own Android version exactly and after an update`() {
        for (record in VerifiedDevices.all) {
            val sdkInt = checkNotNull(record.recordedSdkInt)
            val exact = DeviceGuard(record.model, record.display, currentManufacturer = "OPPO",
                currentFingerprint = record.fingerprint.orEmpty(), currentSdkInt = sdkInt)
            assertEquals(DeviceVerification.EXACT_BUILD, exact.verification)
            // FINGERPRINTの「:16/」などはAndroidのメジャーバージョン。登録したsdkIntとの対応を確かめる。
            val release = record.fingerprint.orEmpty().substringAfter(':').substringBefore('/').toInt()
            assertEquals(release + 20, sdkInt)
            val updated = otaGuard(record.model, sdkInt, record.fingerprint.orEmpty() + "-next")
            assertEquals(DeviceVerification.SAME_MODEL_ANDROID, updated.verification)
            assertFalse(exact.safetyKey == updated.safetyKey)
        }
    }

    @Test fun `a record with an unknown fingerprint does not extend to other builds`() {
        val record = VerifiedDevices.reno13A.copy(fingerprint = "unknown")
        val guard = DeviceGuard(record.model, "other-build", listOf(record), currentManufacturer = "OPPO",
            currentFingerprint = "other-fingerprint", currentSdkInt = 36)
        assertEquals(DeviceVerification.UNVERIFIED, guard.verification)
    }

    @Test fun `a record without fingerprint does not extend to other builds`() {
        val record = VerifiedDevices.reno13A.copy(fingerprint = null)
        val guard = DeviceGuard(record.model, "other-build", listOf(record), currentManufacturer = "OPPO",
            currentFingerprint = "other-fingerprint", currentSdkInt = 36)
        assertEquals(DeviceVerification.UNVERIFIED, guard.verification)
    }

    private fun otaGuard(model: String, sdkInt: Int, fingerprint: String, manufacturer: String = "OPPO") = DeviceGuard(
        currentModel = model,
        currentDisplay = "$model-ota-build",
        currentManufacturer = manufacturer,
        currentBrand = manufacturer,
        currentFingerprint = fingerprint,
        currentSdkInt = sdkInt,
    )

    @Test fun `same display with a changed OS fingerprint invalidates saved safety state`() {
        val before = DeviceGuard("other", "same-display", currentManufacturer = "OPPO", currentFingerprint = "build-A")
        val after = DeviceGuard("other", "same-display", currentManufacturer = "OPPO", currentFingerprint = "build-B")
        assertFalse(before.safetyKey == after.safetyKey)
    }

    @Test
    fun `exact model display and fingerprint is verified`() {
        val guard = VerifiedTestDevice.guard()
        assertTrue(guard.isVerified)
    }

    @Test
    fun `same OPPO model after OTA is unverified`() {
        val guard = DeviceGuard(
            currentModel = VerifiedDevices.findX9Jp.model,
            currentDisplay = "CPH2797_16.0.11.000(EX01)",
            currentFingerprint = "test-ota-fingerprint",
            currentManufacturer = "OPPO",
            currentBrand = "OPPO",
        )
        assertFalse(guard.isVerified)
    }

    @Test
    fun `different model is unverified`() {
        val guard = DeviceGuard(currentModel = "Pixel_8", currentDisplay = "AP4A.250105.002")
        assertFalse(guard.isVerified)
    }

    @Test
    fun `current exposes the raw model and display for display purposes`() {
        val guard = DeviceGuard(currentModel = "Pixel_8", currentDisplay = "AP4A.250105.002")
        assertTrue(guard.current.model == "Pixel_8" && guard.current.display == "AP4A.250105.002")
    }

    @Test
    fun `verified registry with multiple entries matches any of them`() {
        val other = SupportedDevice(model = "CPH2719", display = "CPH2719_15.0.1.000(EX01)", fingerprint = "test-other")
        val guard = DeviceGuard(
            currentModel = other.model,
            currentDisplay = other.display,
            currentFingerprint = other.fingerprint!!,
            verifiedDevices = listOf(VerifiedDevices.findX9Jp, other),
        )
        assertTrue(guard.isVerified)
    }

    @Test
    fun `unlisted device is unverified`() {
        val other = SupportedDevice(model = "CPH2719", display = "CPH2719_15.0.1.000(EX01)", fingerprint = "test-other")
        val guard = DeviceGuard(
            currentModel = "Pixel_8",
            currentDisplay = "AP4A.250105.002",
            verifiedDevices = listOf(VerifiedDevices.findX9Jp, other),
        )
        assertFalse(guard.isVerified)
    }

    @Test
    fun `empty verified list never labels a device verified`() {
        val guard = DeviceGuard(
            currentModel = VerifiedDevices.findX9Jp.model,
            currentDisplay = VerifiedDevices.findX9Jp.display,
            verifiedDevices = emptyList(),
        )
        assertFalse(guard.isVerified)
    }

    @Test
    fun `unlisted OPPO model is never called verified`() {
        val guard = DeviceGuard("other", "build", currentManufacturer = "oppo", currentBrand = "OPPO", currentFingerprint = "test-oppo")
        assertFalse(guard.isVerified)
    }

    @Test
    fun `vendor names and missing identity do not grant verified status`() {
        for (vendor in listOf("", "Oplus", "OnePlus", "realme", "NotOPPO")) {
            assertTrue(DeviceGuard("other", "build", currentManufacturer = vendor,
                currentBrand = vendor, currentFingerprint = "test-other").verification == DeviceVerification.UNVERIFIED)
        }
        assertEquals(DeviceVerification.UNVERIFIED,
            DeviceGuard("", "build", currentManufacturer = "OPPO").verification)
        assertEquals(DeviceVerification.UNVERIFIED,
            DeviceGuard("other", "", currentManufacturer = "OPPO").verification)
        assertEquals(DeviceVerification.UNVERIFIED,
            DeviceGuard("other", "build", currentManufacturer = "OPPO", currentFingerprint = "").verification)
        assertEquals(DeviceVerification.UNVERIFIED,
            DeviceGuard("other", "build", currentManufacturer = "OPPO", currentFingerprint = "unknown").verification)
    }

    @Test fun `changed fingerprint is unverified even with identical model and display`() {
        val record = VerifiedTestDevice.record
        val guard = DeviceGuard(record.model, record.display, listOf(record),
            currentManufacturer = "OPPO", currentFingerprint = "updated-test-fingerprint")
        assertFalse(guard.isVerified)
    }

    @Test fun `historical record without fingerprint never grants verified exception`() {
        val record = observedFindX9.copy(fingerprint = null)
        val guard = DeviceGuard(record.model, record.display, verifiedDevices = listOf(record),
            currentManufacturer = "OPPO", currentFingerprint = observedFindX9.fingerprint!!)
        assertFalse(guard.isVerified)
    }
}
