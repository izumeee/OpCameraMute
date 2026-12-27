package com.izumiapps.cameramute.tile

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EnableAfterUnlockTest {
    private var enabled = 0
    private var opened = 0

    @Test
    fun enablesOnceTheKeyguardClearsAfterTheUnlockCallback() = runTest {
        enableAfterUnlock({ currentTime < 400 }, { enabled++; true }, { opened++ })

        assertEquals(400, currentTime)
        assertEquals(1, enabled)
        assertEquals(0, opened)
    }

    @Test
    fun enablesImmediatelyWhenAlreadyUnlocked() = runTest {
        enableAfterUnlock({ false }, { enabled++; true }, { opened++ })

        assertEquals(0, currentTime)
        assertEquals(1, enabled)
    }

    @Test
    fun opensTheAppWithoutEnablingWhenStillLockedAfterTheLimit() = runTest {
        enableAfterUnlock({ true }, { enabled++; true }, { opened++ })

        assertEquals(3_000, currentTime)
        assertEquals(0, enabled)
        assertEquals(1, opened)
    }

    @Test
    fun opensTheAppWhenEnablingIsRefused() = runTest {
        enableAfterUnlock({ false }, { false }, { opened++ })

        assertEquals(1, opened)
    }

    @Test
    fun aLaterTapCancelsTheWaitingEnable() = runTest {
        val requests = AfterUnlockRequests(this)
        requests.run(requests.newTap(), { currentTime < 400 }, { enabled++; true }, { opened++ }, {})
        advanceTimeBy(200)
        requests.newTap()
        advanceUntilIdle()

        assertEquals(0, enabled)
        assertEquals(0, opened)
    }

    @Test
    fun ignoresAnUnlockCallbackThatArrivesAfterALaterTap() = runTest {
        val requests = AfterUnlockRequests(this)
        val first = requests.newTap()
        requests.newTap()
        requests.run(first, { false }, { enabled++; true }, { opened++ }, {})
        advanceUntilIdle()

        assertEquals(0, enabled)
        assertEquals(0, opened)
    }

    @Test
    fun aLaterTapDoesNotCancelAnEnableThatAlreadyStarted() = runTest(UnconfinedTestDispatcher()) {
        // サービスのMainScopeと同じく、登録より先に本体が走りうるディスパッチャーで確かめる。
        val requests = AfterUnlockRequests(this)
        val write = CompletableDeferred<Unit>()
        requests.run(requests.newTap(), { false }, { write.await(); enabled++; true }, { opened++ }, {})
        requests.newTap()
        write.complete(Unit)

        assertEquals(1, enabled)
    }

    @Test
    fun aTapIgnoredWhileTheFirstIsStillRunningKeepsItsUnlockRequest() = runTest {
        val requests = AfterUnlockRequests(this)
        val read = CompletableDeferred<Unit>()
        var handled = 0
        var first = 0
        requests.tap { first = it; handled++; read.await() }
        advanceUntilIdle()
        requests.tap { handled++ }
        read.complete(Unit)
        advanceUntilIdle()
        requests.run(first, { false }, { enabled++; true }, { opened++ }, {})
        advanceUntilIdle()

        assertEquals(1, handled)
        assertEquals(1, enabled)
    }
}
