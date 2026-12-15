package com.fitlog.offline

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.feature.training.DeviceWorkoutClock
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class DeviceClockTest {
    @Test fun bootTokenIsStableLocallyAndChangesAfterRebootOrPortableRestore(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putInt(context.contentResolver,Settings.Global.BOOT_COUNT,50)
        val first=DeviceWorkoutClock(context).bootId()
        assertTrue(first>=0);assertEquals(first,DeviceWorkoutClock(context).bootId())
        Settings.Global.putInt(context.contentResolver,Settings.Global.BOOT_COUNT,51)
        val rebooted=DeviceWorkoutClock(context).bootId();assertNotEquals(first,rebooted)
        context.getSharedPreferences("clock_identity",Context.MODE_PRIVATE).edit().clear().commit()
        assertNotEquals(rebooted,DeviceWorkoutClock(context).bootId())
    }
}
