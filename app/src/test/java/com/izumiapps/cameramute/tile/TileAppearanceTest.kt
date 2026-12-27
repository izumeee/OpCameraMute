package com.izumiapps.cameramute.tile

import android.content.Context
import android.service.quicksettings.Tile
import androidx.test.core.app.ApplicationProvider
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.audiopolicy.ForceUseState
import com.izumiapps.cameramute.shizuku.ShizukuConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TileAppearanceTest {
    private val audioStates = listOf(
        null,
        ForceUseState.GenuineEnforced,
        ForceUseState.MuteAssistActive,
        ForceUseState.UnmanagedUnforced,
        ForceUseState.Unexpected(7),
    )

    private fun needsApp(subtitleRes: Int, statusRes: Int = R.string.tile_status_needs_check) =
        TileAppearance(Tile.STATE_INACTIVE, subtitleRes, statusRes, opensApp = true)

    @Test
    fun unsupportedBackendIsShownInsteadOfAnyCachedAudioState() {
        for (audioState in audioStates) {
            assertEquals(
                needsApp(R.string.state_shizuku_unsupported_backend),
                tileAppearance(ShizukuConnectionState.UNSUPPORTED_BACKEND, audioState, isBusy = false, silentOrVibrate = true),
            )
        }
    }

    @Test
    fun readyConnectionShowsTheReadAudioState() {
        val expected = listOf(
            ForceUseState.GenuineEnforced to TileAppearance(Tile.STATE_INACTIVE, R.string.state_genuine),
            ForceUseState.MuteAssistActive to TileAppearance(Tile.STATE_ACTIVE, R.string.state_mute_assist),
            ForceUseState.UnmanagedUnforced to needsApp(R.string.state_unmanaged_unforced),
            ForceUseState.Unexpected(7) to needsApp(R.string.state_unexpected_value),
            null to needsApp(R.string.state_unknown),
        )
        for ((audioState, appearance) in expected) {
            assertEquals(appearance, tileAppearance(ShizukuConnectionState.READY, audioState, isBusy = false, silentOrVibrate = true))
        }
    }

    @Test
    fun onlyABusyTileIsUnclickable() {
        for (connection in ShizukuConnectionState.entries) {
            for (audioState in audioStates) {
                assertEquals(
                    TileAppearance(Tile.STATE_UNAVAILABLE, R.string.state_unknown),
                    tileAppearance(connection, audioState, isBusy = true, silentOrVibrate = false),
                )
            }
        }
    }

    @Test
    fun unreadyConnectionNeverShowsACachedAudioState() {
        for (audioState in audioStates) {
            for (connection in listOf(
                ShizukuConnectionState.NOT_AVAILABLE,
                ShizukuConnectionState.PERMISSION_DENIED,
            )) {
                assertEquals(needsApp(R.string.state_unknown, R.string.tile_status_disconnected), tileAppearance(connection, audioState, isBusy = false, silentOrVibrate = true))
            }
        }
    }

    @Test
    fun activeTileWarnsWhenTheRingerIsBackToNormal() {
        assertEquals(
            TileAppearance(Tile.STATE_ACTIVE, R.string.state_mute_assist, R.string.tile_status_ringer_normal),
            tileAppearance(
                ShizukuConnectionState.READY, ForceUseState.MuteAssistActive, isBusy = false, silentOrVibrate = false,
            ),
        )
        assertEquals(
            TileAppearance(Tile.STATE_INACTIVE, R.string.state_genuine),
            tileAppearance(
                ShizukuConnectionState.READY, ForceUseState.GenuineEnforced, isBusy = false, silentOrVibrate = false,
            ),
        )
    }

    @Test
    fun attentionStatesSwapTheIconAndSayTheStatusAloud() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        fun shown(connection: ShizukuConnectionState, audio: ForceUseState?, silent: Boolean) =
            tileAppearance(connection, audio, isBusy = false, silentOrVibrate = silent)
                .let { listOf(it.contentDescription(resources), it.iconRes) }

        val ready = ShizukuConnectionState.READY
        val name = "無音補助-オッポカメラ無音化（非公式）"
        val normalIcon = R.drawable.ic_tile_camera_mute
        val attention = R.drawable.ic_tile_attention
        assertEquals(listOf(name, normalIcon), shown(ready, ForceUseState.GenuineEnforced, silent = false))
        assertEquals(listOf(name, normalIcon), shown(ready, ForceUseState.MuteAssistActive, silent = true))
        assertEquals(
            listOf("$name、未接続", attention),
            shown(ShizukuConnectionState.NOT_AVAILABLE, ForceUseState.MuteAssistActive, silent = true),
        )
        assertEquals(
            listOf("$name、音が鳴ります", attention),
            shown(ready, ForceUseState.MuteAssistActive, silent = false),
        )
    }

    @Test
    fun tapTargetSurvivesServiceRecreationAndIsKeptWhileBusy() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun remember(connection: ShizukuConnectionState, isBusy: Boolean = false) = TileTapTarget(context).remember(
            tileAppearance(connection, ForceUseState.GenuineEnforced, isBusy, silentOrVibrate = true),
        )
        assertFalse(TileTapTarget(context).opensApp)

        remember(ShizukuConnectionState.NOT_AVAILABLE)
        assertTrue(TileTapTarget(context).opensApp)

        remember(ShizukuConnectionState.READY, isBusy = true)
        assertTrue(TileTapTarget(context).opensApp)

        remember(ShizukuConnectionState.READY)
        assertFalse(TileTapTarget(context).opensApp)
    }

    @Test
    fun attentionStatesShowNoSubtitle() {
        val ready = ShizukuConnectionState.READY
        fun subtitle(silent: Boolean) =
            tileAppearance(ready, ForceUseState.MuteAssistActive, isBusy = false, silentOrVibrate = silent).shownSubtitleRes

        assertEquals(R.string.state_mute_assist, subtitle(silent = true))
        assertNull(subtitle(silent = false))
    }
}
