package com.izumiapps.cameramute.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.izumiapps.cameramute.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class OpenSourceLicenseAssetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun `license screen covers font Shizuku and Apache components with bundled full texts`() {
        assertEquals("オープンソースライセンス", context.getString(R.string.ui_action_open_source_licenses))
        assertEquals(
            listOf(
                "licenses/noto_sans_jp_OFL.txt",
                "licenses/shizuku_api_MIT.txt",
                "licenses/apache_license_2.0.txt",
            ),
            openSourceLicenses.map { it.assetPath },
        )
        openSourceLicenses.forEach { entry ->
            assertTrue("Empty license text: ${entry.assetPath}", readAsset(entry.assetPath).isNotBlank())
        }
    }

    @Test fun `font license keeps the Noto copyright and OFL text`() {
        val entry = license("Noto Sans JP")
        assertEquals("SIL Open Font License 1.1", entry.license)
        val text = readAsset(entry.assetPath)
        listOf("Copyright 2014-2021 Adobe", "SIL OPEN FONT LICENSE Version 1.1")
            .forEach { required -> assertTrue("Missing font notice: $required", text.contains(required)) }
    }

    @Test fun `Shizuku license keeps the upstream copyright and permission notice`() {
        val entry = license("Shizuku API / Provider")
        assertEquals("MIT License", entry.license)
        val text = readAsset(entry.assetPath)
        listOf(
            "MIT License",
            "Copyright (c) 2021 RikkaW",
            "Permission is hereby granted, free of charge",
            "The above copyright notice and this permission notice shall be included in all",
            "THE SOFTWARE IS PROVIDED \"AS IS\"",
        ).forEach { required -> assertTrue("Missing Shizuku notice: $required", text.contains(required)) }
        // RikkaApps/Shizuku-API の LICENSE と同一のバイト列であることを固定する。
        assertEquals(SHIZUKU_LICENSE_SHA256, sha256(entry.assetPath))
    }

    @Test fun `Apache license lists AndroidX Kotlin and coroutines with the full license text`() {
        val entry = license("AndroidX / Kotlin / kotlinx")
        assertEquals("Apache License 2.0", entry.license)
        val components = context.getString(checkNotNull(entry.components))
        listOf("AndroidX", "Jetpack Compose", "Kotlin標準ライブラリー", "kotlinx.coroutines")
            .forEach { required -> assertTrue("Missing Apache component: $required", components.contains(required)) }
        val text = readAsset(entry.assetPath)
        listOf("Apache License", "Version 2.0, January 2004", "TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION", "END OF TERMS AND CONDITIONS")
            .forEach { required -> assertTrue("Missing Apache text: $required", text.contains(required)) }
        // https://www.apache.org/licenses/LICENSE-2.0.txt と同一のバイト列であることを固定する。
        assertEquals(APACHE_LICENSE_SHA256, sha256(entry.assetPath))
    }

    private fun license(name: String): OpenSourceLicense = openSourceLicenses.single { it.name == name }

    private fun readAsset(path: String): String = context.assets.open(path)
        .bufferedReader(Charsets.UTF_8).use { it.readText() }

    private fun sha256(path: String): String = context.assets.open(path).use { input ->
        MessageDigest.getInstance("SHA-256").digest(input.readBytes()).joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val SHIZUKU_LICENSE_SHA256 = "64870037f294b6f2b75c8ebe77cc0702acb3b64f86b4b0e58bf8558525303686"
        const val APACHE_LICENSE_SHA256 = "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30"
    }
}
