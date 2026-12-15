package com.fitlog.offline

import android.content.Context
import com.fitlog.offline.sheets.*
import org.json.*
import java.io.IOException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28],application=android.app.Application::class)
class SheetsSyncTest {
    private lateinit var db:FitLogDatabase
    private lateinit var repo:FitLogRepository
    @Before fun setup() {
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),FitLogDatabase::class.java)
            .allowMainThreadQueries().build()
        repo=FitLogRepository(db)
    }
    @After fun close() { db.close() }
    private val dao get()=repo.dao
    private val link=SheetsLink(target=Publication.target,epoch="test")
    private suspend fun weight(day:Long,n:Double)=repo.patchBody(day,BodyPatch(mapOf(BodyMetric.WEIGHT to n),"私密备注"))
    private val food=FoodIngredientEntity("x","=NOT_A_FORMULA",category="谷物",kcal100=123.0,protein100=3.0,carbs100=20.0,fat100=1.0,fiber100=1.0,source="测试")

    @Test fun explicitOptInWholeDayCoalescingAndPause()=runTest{
        weight(8,60.0)
        dao.insertFood(food)
        val id=repo.addFood(7,"早餐",food,100.0,"饮食私密备注")
        assertNull(dao.pendingVersion())
        dao.link(link)
        assertNull(dao.lastVersion(8))
        weight(7,72.0)
        val first=dao.pendingVersion()!!
        weight(7,72.5)
        val last=dao.pendingVersion()!!
        assertEquals(first.version,last.version)
        assertNotEquals(first.digest,last.digest)
        assertFalse(last.payload.contains("私密备注"))
        assertTrue(last.payload.contains(food.name))
        assertEquals(72.5,JSONArray(last.payload).getJSONArray(4).getJSONArray(0).getDouble(1),0.00001)
        repo.editFoodEntry(id,delta=5.0)
        repo.editFoodEntry(id,delta=5.0)
        assertEquals(2,dao.pendingVersions().first())
        assertEquals("",dao.pendingVersion()!!.mergeKey)
        val before=dao.foodEntriesOnce(7)
        repo.deleteFoodEntry(before.single())
        repo.restoreFoodDay(7,emptyList(),before)
        assertEquals(4,dao.pendingVersions().first())
        dao.link(link.copy(enabled=false))
        weight(7,75.0)
        assertEquals(4,dao.pendingVersions().first())
        dao.link(link)
        assertTrue(dao.stage(7,"手动补传"))
        assertFalse(dao.stage(7,"手动补传"))
        assertNull(dao.lastVersion(8))
    }

    @Test fun activeDraftAndHistoryEditsStayPrivateUntilExplicitSave()=runTest {
        dao.link(link)
        dao.insertExercise(ExerciseEntity("test","卧推",primaryMuscle="胸",equipment="杠铃",movementPattern="推"))
        val w=repo.startWorkout("训练一","胸",9L,"私密备注")
        val move=repo.addExercise(w,"test")
        val id=repo.addSet(move)
        dao.updateSet(dao.trainingSet(id)!!.copy(weightKg=22.5,reps=8,completed=true))
        weight(9,70.0)
        assertFalse(dao.lastVersion(9)!!.payload.contains("卧推"))
        repo.finishWorkout(w)
        val version=dao.lastVersion(9)!!
        assertTrue(version.payload.contains("卧推"))
        assertFalse(version.payload.contains("私密备注"))
        assertEquals(1,dao.history(9,9,"卧推",20,listOf("胸部")).first().size)
        val w2=repo.startWorkout(day=10L)
        val m2=repo.addExercise(w2,"test")
        val s2=repo.addSet(m2)
        dao.updateSet(dao.trainingSet(s2)!!.copy(weightKg=25.0,reps=null))
        repo.previousValues(w2,listOf(m2),1,true)
        assertEquals(25.0,dao.trainingSet(s2)!!.weightKg!!,0.0)
        assertEquals(8,dao.trainingSet(s2)!!.reps)
        dao.updateSet(dao.trainingSet(s2)!!.copy(completed=true))
        assertEquals(listOf("卧推 · 重量新高"),dao.newBests(dao.workout(w2)!!))
        repo.finishWorkout(w2)
        repo.beginWorkoutEdit(w)
        dao.updateWorkout(dao.workout(w)!!.copy(dateEpochDay=11L,name="修改后的标题"))
        weight(9,71.0)
        assertTrue(dao.lastVersion(9)!!.payload.contains("训练一"))
        assertFalse(dao.lastVersion(9)!!.payload.contains("修改后的标题"))
        assertNull(dao.lastVersion(11))
        repo.saveWorkoutEdit(w)
        assertFalse(dao.lastVersion(9)!!.payload.contains("卧推"))
        assertTrue(dao.lastVersion(11)!!.payload.contains("修改后的标题"))
        val deleted=repo.deleteWorkout(w)
        assertTrue(dao.lastVersion(11)!!.payload.contains("已清空"))
        repo.restoreWorkout(deleted)
        assertTrue(dao.lastVersion(11)!!.payload.contains("修改后的标题"))
    }

    @Test fun lostReceiptsRecoverWithoutDuplicateRowsAndClearPreservesHistory()=runTest{
        dao.link(link)
        dao.insertFood(food)
        val id=repo.addFood(8,"早餐",food,80.0)
        val v=dao.lastVersion(8)!!
        val api=MemorySheets()
        val publisher=Publisher(api)
        publisher.initialize()
        for(stage in listOf("stage","commit")){
            api.fail=stage
            assertTrue(runCatching{publisher.publish(v)}.exceptionOrNull() is IOException)
        }
        publisher.publish(v)
        assertEquals(2,api.rows[3].size)
        assertEquals(2,api.rows[6].size)
        assertEquals("是",api.rows[3][1][2])
        assertEquals(food.name,api.rows[3][1][5])
        repo.deleteFoodEntry(dao.foodEntry(id)!!)
        val clear=dao.lastVersion(8)!!
        publisher.publish(clear)
        assertEquals(2,api.rows[0].size)
        assertEquals("已清空",api.rows[0][1][2])
        assertEquals(3,api.rows[6].size)
        assertEquals("否",api.rows[6][1][2])
        assertEquals("否",api.rows[3][1][2])
        assertEquals("是",api.rows[6][2][2])
        api.rows[2][0][0]="错误表头"
        assertTrue(runCatching{publisher.initialize()}.isFailure)
    }

    @Test fun recoveryScoresAreSeparateAndDeleteAndUndoPublishFullDays()=runTest{
        dao.link(link)
        repo.patchRecovery(20,RecoveryPatch(mapOf(RecoveryMetric.SLEEP to 7.0),notes="私密备注"))
        repo.patchRecovery(20,RecoveryPatch(mapOf(RecoveryMetric.SLEEP to 7.5)))
        assertEquals(1,dao.pendingVersions().first())
        repo.patchRecovery(20,RecoveryPatch(scores=mapOf(RecoveryScore.QUALITY to 4)))
        val before=dao.lastVersion(20)!!
        assertFalse(before.payload.contains("私密备注"))
        assertEquals(2,dao.pendingVersions().first())
        val removed=repo.deleteRecovery(20)
        assertTrue(dao.lastVersion(20)!!.payload.contains("已清空"))
        repo.restoreRecovery(20,null,removed.before)
        assertEquals(before.digest,dao.lastVersion(20)!!.digest)
        assertEquals(4,dao.pendingVersions().first())
    }

    @Test fun longTextSplitsBetweenCharacters(){
        val text="字".repeat(37999)+"💪"+"试".repeat(40000)
        val chunks=Publication.chunks(text)
        assertEquals(text,chunks.joinToString(""))
        assertTrue(chunks.all{it.length<=38000&&!it.last().isHighSurrogate()})
    }

    @Test fun upgradingPersonalGrantStopsQueueWithoutLosingUnsentVersions()=runTest{
        dao.link(link)
        weight(7,63.0)
        val pending=dao.pendingVersion()!!
        db.pauseLegacyConnection()
        val paused=dao.link()!!
        assertFalse(paused.enabled)
        assertTrue(paused.pausedForAuth)
        assertNull(paused.credentialId)
        assertNotEquals(link.epoch,paused.epoch)
        weight(8,64.0)
        assertEquals(1,dao.pendingVersions().first())
        assertEquals(pending.version,dao.pendingVersion()!!.version)
        db.pauseLegacyConnection()
        assertEquals(paused,dao.link())
        val service=link.copy(epoch=serviceEpoch())
        dao.link(service)
        db.pauseLegacyConnection()
        if(Publication.configured)assertEquals(service,dao.link()) else assertFalse(dao.link()!!.enabled)
    }
    @Test fun existingHeadersRequireAtomicEditorProbeAndOriginalFile(){
        val sheet=MemorySheets()
        val before=sheet.rows.toString()
        val publisher=Publisher(sheet)
        publisher.initialize()
        assertEquals(0,sheet.batches.size)
        publisher.initialize(checkEditor=true)
        val batch=sheet.batches.single()
        assertEquals(2,batch.size)
        val add=batch[0].getJSONObject("addNamedRange").getJSONObject("namedRange")
        assertEquals(add.getString("namedRangeId"),batch[1].getJSONObject("deleteNamedRange").getString("namedRangeId"))
        assertEquals(before,sheet.rows.toString())
        sheet.sheetId="wrong"
        assertTrue(runCatching{publisher.initialize(checkEditor=true)}.isFailure)
        assertEquals(1,sheet.batches.size)
        sheet.sheetId=Publication.target
        sheet.readOnly=true
        assertEquals(403,(runCatching{publisher.initialize(checkEditor=true)}.exceptionOrNull() as HttpProblem).status)
    }
    private class MemorySheets:SheetsTransport{
        var sheetId=Publication.target
        var readOnly=false
        val batches=mutableListOf<List<JSONObject>>()
        val rows=Publication.headers.map{mutableListOf(it.map<String,Any?>{s->s}.toMutableList())}
        var fail=""
        override fun meta()=obj("spreadsheetId" to sheetId,"properties" to obj("title" to "健身饮食"),"sheets" to JSONArray(
            Publication.tabs.mapIndexed{i,title->obj("properties" to obj("title" to title,"sheetId" to i))}))
        override fun read(ranges:List<String>)=ranges.map{range->
            val list=rows[Publication.tabs.indexOf(range.substringBefore("!").trim('\''))]
            if(range.endsWith("A2:C"))list.drop(1).map{it.take(3)}else{
                val (first,last)=Regex("[0-9]+").findAll(range.substringAfter("!")).map{it.value.toInt()}.toList()
                list.subList(first-1,last).map{it.toList()}
            }
        }
        override fun write(requests:List<JSONObject>){
            if(readOnly)throw HttpProblem(403,60)
            batches.add(requests)
            var stage="stage"
            for(req in requests){
                req.optJSONObject("appendCells")?.let{a->
                    val i=a.getInt("sheetId")
                    if(i==6)stage="commit"
                    a.getJSONArray("rows").list().forEach{r->
                        val row=(r as JSONObject).getJSONArray("values").list().map{v->
                            val value=(v as JSONObject).optJSONObject("userEnteredValue")
                            check(value?.has("formulaValue")!=true)
                            value?.let{it.get(it.keys().next())}
                        }
                        assertEquals(Publication.headers[i].size,row.size)
                        rows[i].add(row.toMutableList())
                    }
                }
                req.optJSONObject("repeatCell")?.let{r->
                    val range=r.getJSONObject("range")
                    for(j in range.getInt("startRowIndex") until range.getInt("endRowIndex")){
                        rows[range.getInt("sheetId")][j][2]=r.getJSONObject("cell").getJSONObject("userEnteredValue").getString("stringValue")
                    }
                }
                req.optJSONObject("deleteDimension")?.getJSONObject("range")?.let{range->
                    rows[range.getInt("sheetId")].subList(range.getInt("startIndex"),range.getInt("endIndex")).clear()
                }
            }
            if(fail==stage){fail="";throw IOException("回执丢失")}
        }
    }
}
