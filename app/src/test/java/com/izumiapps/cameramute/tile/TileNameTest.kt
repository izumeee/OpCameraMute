package com.izumiapps.cameramute.tile

import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.izumiapps.cameramute.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TileNameTest {
    @Test
    fun `tile is named after what it switches in the add list and after placing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val service = context.packageManager.getServiceInfo(
            ComponentName(context, CameraSoundAssistTileService::class.java), 0,
        )
        assertEquals("無音補助", service.loadLabel(context.packageManager).toString())
        assertEquals("オポミューター", context.getString(R.string.app_name))
        assertEquals("無音補助-オポミューター", context.getString(R.string.tile_placed_label))
    }
}
