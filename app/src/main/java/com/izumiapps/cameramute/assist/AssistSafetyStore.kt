package com.izumiapps.cameramute.assist

import android.content.Context
import androidx.core.content.edit

/** 同意は端末/ビルドごとに扱う。 */
interface AssistSafetyStore {
    var consentAccepted: Boolean

    /** 表示専用。音設定の書き込みや復元の許可には使わない。 */
    var observedActive: Boolean
}

class PreferencesAssistSafetyStore(
    context: Context,
    deviceKey: String,
    /** 記録なし復元の対象ビルドに限り、観測した無音補助中の表示を同じ起動回で引き継ぐ。 */
    private val observationBoot: Int = -1,
) : AssistSafetyStore {
    private val prefs = context.getSharedPreferences("manual_assist_safety_v1", Context.MODE_PRIVATE)
    private val prefix = "$deviceKey:"

    private fun read(name: String): Boolean = try {
        prefs.getBoolean(prefix + name, false)
    } catch (_: ClassCastException) {
        false
    }
    private fun write(name: String, value: Boolean) {
        check(prefs.edit().putBoolean(prefix + name, value).commit()) { "同意状態の保存に失敗しました" }
    }

    override var consentAccepted: Boolean
        get() = read("consent")
        set(value) = write("consent", value)

    override var observedActive: Boolean
        get() = observationBoot >= 0 && runCatching { prefs.getInt(prefix + "active_boot", -1) }.getOrDefault(-1) == observationBoot
        set(value) {
            if (observationBoot < 0) return
            val key = prefix + "active_boot"
            if (value) prefs.edit { putInt(key, observationBoot) }
            else if (prefs.contains(key)) prefs.edit { remove(key) }
        }
}
