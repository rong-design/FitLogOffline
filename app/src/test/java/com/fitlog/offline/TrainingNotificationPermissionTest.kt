package com.fitlog.offline

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.*
import com.fitlog.offline.feature.training.*
import com.fitlog.offline.settings.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35])
class TrainingNotificationPermissionTest {
    @Test fun deniedAndRevokedPermissionCannotPublishOrMutateAndOldSettingsDefaultOff()=runBlocking {
        val app=ApplicationProvider.getApplicationContext<FitLogApplication>()
        withTimeout(20_000){app.seedState.first{it is SeedState.Ready}}
        val repo=FitLogRepository(app.database);val settings=SettingsRepository(app);val before=settings.settings.first()
        val manager=app.getSystemService(NotificationManager::class.java)
        try {
            app.trainingNotifications.invalidate();repo.dao.clearWorkouts()
            settings.restoreSnapshot("{}".toByteArray());assertFalse(settings.settings.first().trainingLockScreenEnabled)
            settings.update(settings.settings.first().copy(trainingLockScreenEnabled=true))
            val ex=repo.saveCustomExercise(ExerciseEntity("notice-permission","卧推",primaryMuscle="胸",equipment="杠铃",movementPattern="推"))
            val w=repo.startWorkout(day=100);val e=repo.addExercise(w,ex.id);val id=repo.addSet(e)
            repo.updateSetWeight(id,20.0);repo.updateSetReps(id,10)
            shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
            app.trainingNotifications.enter(w);assertFalse(TrainingNotifications.canPost(app));assertTrue(manager.activeNotifications.none{it.id==TrainingNotifications.ID})
            shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            app.trainingNotifications.enter(w);assertTrue(manager.activeNotifications.any{it.id==TrainingNotifications.ID})
            val prefs=app.getSharedPreferences("training_notice_device",Context.MODE_PRIVATE)
            val action=NoticeAction(prefs.getString("token",null)!!,w,id,"$id:0","complete")
            // URI round-trip is what delivers a process-independent immutable PendingIntent target.
            val restored=NoticeAction.parse(android.content.Intent.parseUri(action.intent(app).toUri(0),0))!!
            assertEquals(action,restored)
            shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
            app.trainingNotifications.dispatch(restored)
            assertFalse(repo.dao.trainingSet(id)!!.completed)
            assertTrue(manager.activeNotifications.none{it.id==TrainingNotifications.ID})
        }finally{app.trainingNotifications.invalidate();repo.dao.clearWorkouts();settings.update(before)}
    }
}
