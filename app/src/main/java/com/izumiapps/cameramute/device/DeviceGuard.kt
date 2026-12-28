package com.izumiapps.cameramute.device

import android.os.Build

/** Play版で実機の動作報告があるビルド。記録なしの復元は基準値を確認した場合だけ許す。 */
data class SupportedDevice(
    val model: String,
    val display: String,
    val fingerprint: String? = null,
    val sdkInt: Int? = null,
    val canRestoreWithoutRecord: Boolean = false,
    /** 確認時のAndroid。表示の判定にだけ使い、完全一致と復元の例外の条件には加えない。 */
    val recordedSdkInt: Int? = sdkInt,
    /** 型番だけでは地域版を区別できない機種で、FINGERPRINTに含まれるべき文字列。表示の判定にだけ使う。 */
    val fingerprintMarker: String? = null,
)

/** 画面に出す検証状況。復元の例外や安全キーの判定には使わない。 */
enum class DeviceVerification {
    /** 機種名・ビルド表示・FINGERPRINTが登録した組と完全一致。 */
    EXACT_BUILD,

    /** 同じ機種・Androidバージョンに確認記録があるが、このビルドでは未確認。 */
    SAME_MODEL_ANDROID,

    UNVERIFIED,
}

/**
 * Play版の同じ音設定方式について実機での確認・報告があるモデルとビルド。
 * 他機種・OTA後のビルドを確認済みとは扱わず、設定値の取得成功だけでここへ追加しない。
 * 現方式の確認範囲は実機試験記録に限定する。raw Binder番号の一般化は禁止。
 */
object VerifiedDevices {
    /** Find X9（CPH2797）は海外版も同じ型番のため、日本版の登録ビルドにある文字列を条件にする。 */
    private const val JP_FINGERPRINT_MARKER = "_JP."

    /** OPPO Find X9 日本版。Play版で無音化・復元を確認したビルド。 */
    val findX9Jp = SupportedDevice(
        model = "CPH2797",
        display = "CPH2797_16.0.10.501(EX01)",
        // 新方式のオン・復元と実音、権限取消・Shizuku停止・再接続を確認した識別情報。
        fingerprint = "OPPO/CPH2797/OP5E8BL1:16/BP2A.250605.015/B.R4T3_JP.d15960_182c05d_17ca7dc:user/release-keys",
        canRestoreWithoutRecord = true,
        recordedSdkInt = 36,
        fingerprintMarker = JP_FINGERPRINT_MARKER,
    )

    /** Find X9日本版。Play版1.0.6（11）で正常動作の実機報告がある。 */
    val findX9JpColorOs17 = SupportedDevice(
        model = "CPH2797",
        display = "CPH2797_17.0.1.200(EX01)",
        fingerprint = "OPPO/CPH2797/OP5E8BL1:17/CP2A.260605.016/B.R4T3_JP.2725d79-5881e-58b40:user/release-keys",
        sdkInt = 37,
        fingerprintMarker = JP_FINGERPRINT_MARKER,
    )

    /** OPPO Reno13 A。Play版の同じ音設定方式で動作確認したビルド。 */
    val reno13A = SupportedDevice(
        model = "A501OP",
        display = "A501OP_16.0.5.1001(EX01)",
        // 新方式のオン・復元と実音を開発者が実機で確認した識別情報。
        fingerprint = "OPPO/A501OP/OP5EC7L1:16/BP2A.250605.015/V.R4T2.1ed97e5_552621_52974b:user/release-keys",
        canRestoreWithoutRecord = true,
        recordedSdkInt = 36,
    )

    /**
     * OPPO Find X10 日本版。Play版と同じ音設定方式の開発ビルドを、「Disable system optimization」をONにした
     * Shizuku方式で使い、無音化と復元後の実音、基準値11を実機で確認した識別情報。
     */
    val findX10Jp = SupportedDevice(
        model = "CPH2911",
        display = "CPH2911_17.0.1.201(EX01)",
        fingerprint = "OPPO/CPH2911JP/OP6659L1:17/CP2A.260605.016/C.R5T3.4591227-1ecdbb6-1ec8cd4:user/release-keys",
        sdkInt = 37,
        canRestoreWithoutRecord = true,
        // 海外版が同じ型番かは確かめていないため、手元の日本版の文字列を条件にする。
        fingerprintMarker = "/CPH2911JP/",
    )

    /** OPPO Find X10 日本版のOTA後ビルド。[findX10Jp] と同じ条件で確認した。 */
    val findX10JpBuild302 = SupportedDevice(
        model = "CPH2911",
        display = "CPH2911_17.0.2.302(EX01)",
        fingerprint = "OPPO/CPH2911JP/OP6659L1:17/CP2A.260605.016/C.R5T3.1b9c3cb_bccac8_bb4210:user/release-keys",
        sdkInt = 37,
        canRestoreWithoutRecord = true,
        fingerprintMarker = "/CPH2911JP/",
    )

    val all: List<SupportedDevice> = listOf(
        findX9Jp,
        findX9JpColorOs17,
        findX10Jp,
        findX10JpBuild302,
        reno13A,
    )
}

data class DeviceInfo(val model: String, val display: String)

/**
 * 検証実績と復元記録の識別情報を保持する。利用可否を機種情報で制限しない。
 * 実際の操作には名前で解決した端末側API、復元記録、Controllerの同意が必要。
 * Android 15以上の条件はmanifestのminSdkでも強制する。
 */
class DeviceGuard(
    private val currentModel: String = Build.MODEL,
    private val currentDisplay: String = Build.DISPLAY,
    private val verifiedDevices: List<SupportedDevice> = VerifiedDevices.all,
    private val currentManufacturer: String = Build.MANUFACTURER.orEmpty(),
    private val currentBrand: String = Build.BRAND.orEmpty(),
    private val currentFingerprint: String = Build.FINGERPRINT.orEmpty(),
    private val currentSdkInt: Int = Build.VERSION.SDK_INT,
) {
    val current: DeviceInfo
        get() = DeviceInfo(currentModel, currentDisplay)

    private val matchedDevice = verifiedDevices.firstOrNull {
        !it.fingerprint.isNullOrBlank() && it.fingerprint != Build.UNKNOWN &&
            it.model == currentModel && it.display == currentDisplay && it.fingerprint == currentFingerprint &&
            (it.sdkInt == null || it.sdkInt == currentSdkInt)
    }

    val isVerified: Boolean
        get() = matchedDevice != null

    val canRestoreWithoutRecord: Boolean
        get() = matchedDevice?.canRestoreWithoutRecord == true

    val verification: DeviceVerification
        get() = when {
            isVerified -> DeviceVerification.EXACT_BUILD
            hasSameModelAndroidRecord() -> DeviceVerification.SAME_MODEL_ANDROID
            else -> DeviceVerification.UNVERIFIED
        }

    private fun hasSameModelAndroidRecord(): Boolean =
        currentManufacturer.equals("OPPO", ignoreCase = true) &&
            currentFingerprint.isNotBlank() && currentFingerprint != Build.UNKNOWN &&
            verifiedDevices.any {
                !it.fingerprint.isNullOrBlank() && it.fingerprint != Build.UNKNOWN &&
                    it.model == currentModel && it.recordedSdkInt == currentSdkInt &&
                    (it.fingerprintMarker == null || it.fingerprintMarker in currentFingerprint)
            }

    /** 同意・実音確認・復元記録をOTAや操作方式の変更後へ引き継がない。 */
    val safetyKey: String
        get() = "named-v1|$currentManufacturer|$currentBrand|$currentModel|$currentDisplay|$currentFingerprint"
}
