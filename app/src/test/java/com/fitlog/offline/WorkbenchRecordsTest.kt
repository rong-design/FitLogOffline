@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package com.fitlog.offline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.*
import com.fitlog.offline.feature.body.BodyRecordViewModel
import com.fitlog.offline.feature.nutrition.NutritionWorkbenchViewModel
import com.fitlog.offline.session.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WorkbenchRecordsTest {
    private lateinit var db:FitLogDatabase
    @Before fun setup(){Dispatchers.setMain(StandardTestDispatcher());db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),FitLogDatabase::class.java).allowMainThreadQueries().build()}
    @After fun close(){db.close();Dispatchers.resetMain()}
    @Test fun blankQuickInputPreservesDataAndExplicitClearIsUndoable()=runTest{
        val repo=FitLogRepository(db);val writer=SessionWriteQueue(backgroundScope,UnconfinedTestDispatcher(testScheduler))
        val history=SessionUndoHistory();val model=BodyRecordViewModel(repo,writer,history)
        model.bodyNumber(100,BodyMetric.WEIGHT,"176.3698","lb","cm");model.bodyNumber(100,BodyMetric.FAT,"18","kg","cm");writer.flush()
        assertEquals(80.0,db.dao().bodyOnce(100)!!.weightKg,0.001)
        model.bodyNumber(100,BodyMetric.FAT,"","kg","cm");writer.flush();assertEquals(18.0,db.dao().bodyOnce(100)!!.bodyFatPercent!!,0.0)
        model.bodyNumber(100,BodyMetric.FAT,"NaN","kg","cm");assertTrue(model.errors.value.isNotEmpty())
        model.clearBody(100,BodyMetric.FAT);writer.flush();assertNull(db.dao().bodyOnce(100)!!.bodyFatPercent)
        model.undo();writer.flush();assertEquals(18.0,db.dao().bodyOnce(100)!!.bodyFatPercent!!,0.0)
        model.redo();writer.flush();assertNull(db.dao().bodyOnce(100)!!.bodyFatPercent)
        writer.close()
    }
    @Test fun queuedFoodAdjustmentsKeepNotesAndSnapshotsAndCanUndoAfterNavigation()=runTest{
        val repo=FitLogRepository(db);val writer=SessionWriteQueue(backgroundScope,UnconfinedTestDispatcher(testScheduler));val store=SessionUndoStore()
        val model=NutritionWorkbenchViewModel(repo,writer,store.history("nutrition"))
        val food=FoodIngredientEntity(id="f",name="米饭",category="谷物",kcal100=100.0,protein100=2.0,carbs100=20.0,fat100=1.0,fiber100=1.0,source="测试")
        db.dao().insertFood(food);model.add(food,100,"午餐");writer.flush()
        val entry=db.dao().foodEntriesOnce(100).single();model.adjust(entry,10.0);model.adjust(entry,10.0);writer.flush()
        assertEquals(120.0,db.dao().foodEntry(entry.id)!!.grams,0.0)
        // 连调只生成一个撤销项。超过窗口后开始新的修改，切页不影响撤销栈。
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(4))
        db.dao().updateFood(food.copy(kcal100=500.0));model.adjust(entry,10.0);writer.flush()
        assertEquals(130.0,db.dao().foodEntry(entry.id)!!.actualKcal,0.0)
        val reentered=NutritionWorkbenchViewModel(repo,writer,store.history("nutrition"));reentered.undo();writer.flush()
        assertEquals(120.0,db.dao().foodEntry(entry.id)!!.grams,0.0)
        reentered.undo();writer.flush()
        assertEquals(100.0,db.dao().foodEntry(entry.id)!!.grams,0.0)
        reentered.redo();writer.flush()
        assertEquals(120.0,db.dao().foodEntry(entry.id)!!.grams,0.0)
        writer.close()
    }
}
