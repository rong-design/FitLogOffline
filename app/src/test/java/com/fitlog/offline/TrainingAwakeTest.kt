package com.fitlog.offline

import android.app.Activity
import android.content.Context
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.feature.training.TrainingAwakeLease
import com.fitlog.offline.settings.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class TrainingAwakeTest {
    @Test fun foregroundLeaseReleasesOnBackgroundAndDispose(){
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        val window=controller.get().window
        val owner=object:LifecycleOwner{override val lifecycle=LifecycleRegistry.createUnsafe(this)}
        val flag=WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        fun awake()=window.attributes.flags and flag!=0
        owner.lifecycle.currentState=Lifecycle.State.STARTED
        val lease=TrainingAwakeLease(window,owner.lifecycle)
        assertFalse(awake())
        owner.lifecycle.currentState=Lifecycle.State.RESUMED;assertTrue(awake())
        owner.lifecycle.currentState=Lifecycle.State.STARTED;assertFalse(awake())
        owner.lifecycle.currentState=Lifecycle.State.RESUMED;assertTrue(awake())
        lease.close();assertFalse(awake())
        owner.lifecycle.currentState=Lifecycle.State.STARTED
        owner.lifecycle.currentState=Lifecycle.State.RESUMED;assertFalse(awake())
        controller.pause().stop().destroy()
    }
    @Test fun settingPersistsAndOldBackupDefaultsToEnabled()=runBlocking{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val repo=SettingsRepository(context);val before=repo.settings.first()
        try{
            repo.update(before.copy(trainingKeepScreenOn=false,trainingLockScreenEnabled=true))
            assertFalse(SettingsRepository(context).settings.first().trainingKeepScreenOn)
            assertTrue(SettingsRepository(context).settings.first().trainingLockScreenEnabled)
            val snapshot=repo.snapshot()
            repo.update(before.copy(trainingKeepScreenOn=true))
            repo.restoreSnapshot(snapshot);assertFalse(repo.settings.first().trainingKeepScreenOn);assertTrue(repo.settings.first().trainingLockScreenEnabled)
            repo.restoreSnapshot("{}".toByteArray());assertTrue(repo.settings.first().trainingKeepScreenOn);assertFalse(repo.settings.first().trainingLockScreenEnabled)
        }finally{repo.update(before)}
    }
}
