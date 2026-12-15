package com.fitlog.offline

import androidx.compose.ui.unit.dp

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.fitlog.offline.data.LookupTypes
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
@LooperMode(LooperMode.Mode.PAUSED)
class CoreUiFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()

    @Before fun resetUserData() {
        val app=ui.activity.application as FitLogApplication
        runBlocking {
            // Backup tests deliberately restore lb/theme preferences. Each UI scenario owns
            // its initial settings rather than depending on another class's execution order.
            SettingsRepository(app).update(UserSettings())
            app.undoStore.clearAll()
            val state=app.seedState.first{it !is SeedState.Loading}
            check(state is SeedState.Ready){"Seed failed: $state"}
            app.database.dao().apply {
                clearWorkouts();clearFoodEntries();clearBodyRecords();clearRecoveryRecords();clearPhotos()
                clearCustomExercises();clearCustomFoods();resetBuiltInExercises();resetBuiltInFoods()
                clearTrainingSummaries();clearNutritionSummaries()
                val parts=lookupOptionsOnce(LookupTypes.TRAINING_PART)
                if(parts.none{!it.deleted}&&parts.isNotEmpty())updateLookupOption(parts.first().copy(deleted=false))
            }
        }
        ui.waitForIdle()
    }

    @Test fun allPagesAndSettingsShareHomeViewportAndHeaderHeight() {
        ui.waitUntil(20_000){ui.onAllNodesWithText("今天").fetchSemanticsNodes().isNotEmpty()}
        val viewport=ui.onNodeWithTag("page-viewport").fetchSemanticsNode().boundsInRoot
        ui.onNodeWithTag("page-header").assertHeightIsEqualTo(56.dp)
        val header=ui.onNodeWithTag("page-header").fetchSemanticsNode().boundsInRoot
        listOf("训练","饮食","身体","分析").forEach{tab->
            ui.onNodeWithContentDescription(tab,useUnmergedTree=true).performClick()
            ui.waitForIdle()
            org.junit.Assert.assertEquals(tab,viewport,ui.onNodeWithTag("page-viewport").fetchSemanticsNode().boundsInRoot)
            val other=ui.onNodeWithTag("page-header").fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertEquals(tab,header.top,other.top,0.5f)
            org.junit.Assert.assertEquals(tab,header.height,other.height,0.5f)
            if(tab=="身体")listOf("恢复","照片","测量").forEach{sub->
                ui.onNodeWithText(sub).performClick()
                org.junit.Assert.assertEquals(sub,viewport,ui.onNodeWithTag("page-viewport").fetchSemanticsNode().boundsInRoot)
            }

        }
        ui.onNodeWithContentDescription("设置",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("个人与单位").fetchSemanticsNodes().isNotEmpty()}
        org.junit.Assert.assertEquals(viewport,ui.onNodeWithTag("page-viewport").fetchSemanticsNode().boundsInRoot)
        listOf("训练与摘要","营养目标","外观","数据与备份","维护与隐私","个人与单位").forEach{section->
            ui.onNodeWithText(section).performScrollTo().performClick()
            org.junit.Assert.assertEquals(section,viewport,ui.onNodeWithTag("page-viewport").fetchSemanticsNode().boundsInRoot)
        }
    }

    @Test fun sheetsShowsOfflineStateUntilExplicitConnectionAndCancelDoesNothing(){
        val dao=(ui.activity.application as FitLogApplication).database.dao()
        ui.onNodeWithContentDescription("设置",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("个人与单位").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("数据与备份").performScrollTo().performClick()
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToNode(hasText("Google Sheets 同步"))
        ui.onNodeWithText("Google Sheets 同步").performClick()
        if(!com.fitlog.offline.sheets.Publication.configured){
            ui.waitUntil(15_000){ui.onAllNodesWithText("未配置目标表格").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("连接 Google 表格").assertDoesNotExist()
            ui.onNodeWithText("导入 JSON 文件").assertDoesNotExist()
            runBlocking{org.junit.Assert.assertNull(dao.link());org.junit.Assert.assertNull(dao.pendingVersion())}
            return
        }
        ui.waitUntil(15_000){ui.onAllNodesWithText("连接 Google 表格").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("预设目标 · 健身饮食").assertIsDisplayed()
        ui.waitUntil(15_000){
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            ui.onNodeWithText("当前记录只保存在本机",substring=true).isDisplayed()
        }
        ui.onNodeWithText("当前记录只保存在本机",substring=true).assertIsDisplayed()
        ui.onNodeWithText("仅同步到你选中的",substring=true).assertDoesNotExist()
        ui.onNodeWithText("开启后，保存或修改记录",substring=true).assertDoesNotExist()
        ui.onNodeWithText("首次连接说明").performScrollTo().performClick()
        ui.onNodeWithText("client_email",substring=true).assertExists()
        ui.onNodeWithText("确定").performClick()
        ui.onNodeWithText("连接 Google 表格").performScrollTo().performClick()
        ui.onNodeWithText("开启后，保存或修改记录",substring=true).assertExists()
        ui.onNodeWithText("导入 JSON 文件").assertExists()
        ui.onNodeWithText("核验并开启同步").assertIsNotEnabled()
        ui.onNodeWithText("确认使用原表「健身饮食」").performScrollTo().performClick()
        ui.onNodeWithText("核验并开启同步").assertIsNotEnabled()
        ui.onNodeWithText("粘贴授权 JSON").performScrollTo().performClick()
        ui.onNodeWithText("读取授权信息").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("授权文件无效",substring=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("核验并开启同步").assertIsNotEnabled()
        ui.onNodeWithText("取消").performScrollTo().performClick()
        ui.onNodeWithText("导入 JSON 文件").assertDoesNotExist()
        runBlocking{
            org.junit.Assert.assertNull(dao.link())
            org.junit.Assert.assertNull(dao.pendingVersion())
        }
    }

    @Test fun leftSwipeRequiresConfirmationAndRightSwipeDoesNothing() {
        val app=ui.activity.application as FitLogApplication
        val repo=com.fitlog.offline.data.FitLogRepository(app.database)
        val id=runBlocking{val id=repo.startWorkout(day=java.time.LocalDate.now().toEpochDay());repo.finishWorkout(id);id}
        ui.onNodeWithContentDescription("训练",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithTag("workout-history-$id").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("workout-history-$id").performTouchInput{swipeRight()}
        ui.onNodeWithText("删除整次训练记录？").assertDoesNotExist()
        fun swipe(){ui.onNodeWithTag("workout-history-$id").performTouchInput{swipeLeft()}}
        swipe();ui.onNodeWithText("删除整次训练记录？").assertIsDisplayed()
        org.junit.Assert.assertNotNull(runBlocking{repo.dao.workout(id)})
        ui.onNodeWithText("取消").performClick();org.junit.Assert.assertNotNull(runBlocking{repo.dao.workout(id)})
        swipe();ui.onNodeWithText("确认删除").performClick()
        ui.waitUntil(15_000){runBlocking{repo.dao.workout(id)==null}}
        ui.onNodeWithContentDescription("撤销").performClick()
        ui.waitUntil(15_000){runBlocking{repo.dao.workout(id)!=null}}
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun completedSupersetHasOneFullActionPerRowAndWholeRowExpandsWithoutChangingCompletion() {
        val app=ui.activity.application as FitLogApplication
        val repo=com.fitlog.offline.data.FitLogRepository(app.database)
        val names=listOf("单侧上斜哑铃卧推长动作名称测试","俯卧撑","绳索夹胸")
        val ids=runBlocking {
            val w=repo.startWorkout(day=java.time.LocalDate.now().toEpochDay())
            names.mapIndexed{i,name->
                val ex=repo.saveCustomExercise(com.fitlog.offline.data.ExerciseEntity("test-$i",name,primaryMuscle="胸",equipment="哑铃",movementPattern="推",bodyweight=i==1,recordType=if(i==1)"自重×次数" else "重量×次数",perSideWeight=i==0))
                val e=repo.addExercise(w,ex.id);val s=repo.addSet(e)
                repo.updateSetWeight(s,20.0+i);repo.updateSetReps(s,10+i);repo.markSetCompleted(s,true,1000L+i*1000,100L+i*1000,1)
                repo.dao.updateWorkoutExercise(repo.dao.workoutExercise(e)!!.copy(supersetGroupId="ui-super"))
                s
            }
        }
        ui.onNodeWithContentDescription("训练",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithTag("completed-set-${ids.last()}").fetchSemanticsNodes().isNotEmpty()}
        val before=runBlocking{repo.dao.allSets()}
        ids.drop(1).forEach{id->ui.onNodeWithTag("completed-action-$id",useUnmergedTree=true).assertHeightIsEqualTo(28.dp)}
        val bounds=ids.map{id->ui.onNodeWithTag("completed-action-$id",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot}
        org.junit.Assert.assertTrue(bounds.zipWithNext().all{(a,b)->a.bottom<=b.top})
        names.forEach{ui.onNodeWithText(it,useUnmergedTree=true).assertIsDisplayed()}
        // Click both the name side and the performance side, away from the checkbox.
        listOf(0.15f,0.85f).forEach{fraction->
            ui.onNodeWithTag("completed-action-${ids.first()}",useUnmergedTree=true).performTouchInput{click(androidx.compose.ui.geometry.Offset(width*fraction,height/2f))}
            ui.onNodeWithText("组详情").performScrollTo().assertIsDisplayed()
            org.junit.Assert.assertEquals(before,runBlocking{repo.dao.allSets()})
            ui.onNodeWithText("01  超级组").performScrollTo().performClick()
        }
        ui.onNodeWithContentDescription("完成第1轮").performScrollTo().performClick()
        ui.waitUntil(15_000){runBlocking{repo.dao.allSets().none{it.completed}}}
        ui.onAllNodesWithContentDescription("完成第1轮").assertCountEquals(1)
    }

    @Test fun createWorkoutFoodBodyAndOpenDataTools() {
        ui.waitUntil(20_000){ui.onAllNodesWithText("今天").fetchSemanticsNodes().isNotEmpty()}
        val homeViewport=ui.onNodeWithTag("page-viewport").fetchSemanticsNode().boundsInRoot

        ui.onNodeWithContentDescription("训练",useUnmergedTree=true).performClick()
        ui.onNodeWithContentDescription("开始空白训练").performClick()
        ui.waitUntil(30_000){ui.onAllNodesWithText("训练部位（可多选）",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        val dao=(ui.activity.application as FitLogApplication).database.dao()
        val workoutPart=runBlocking{dao.lookupOptionsOnce(LookupTypes.TRAINING_PART).first{!it.deleted}.name}
        try {
            ui.waitUntil(30_000){
                runCatching { ui.onNodeWithTag("workout-info-scroll",useUnmergedTree=true).performScrollToNode(hasTestTag("workout-part-$workoutPart"));true }.getOrDefault(false)
            }
        }catch(error:Throwable) {
            println("WORKOUT_PART_OPTIONS="+runBlocking{dao.lookupOptionsOnce(LookupTypes.TRAINING_PART)})
            fun dump(node:androidx.compose.ui.semantics.SemanticsNode,depth:Int=0) {
                println("${" ".repeat(depth)}${node.config} bounds=${node.boundsInRoot}")
                node.children.forEach{dump(it,depth+1)}
            }
            ui.onAllNodes(isRoot(),useUnmergedTree=true).fetchSemanticsNodes().forEach{dump(it)}
            throw error
        }
        ui.onNodeWithTag("workout-part-$workoutPart",useUnmergedTree=true).performClick()
        ui.onNodeWithText("开始").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("添加第一个动作开始记录").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("撤销").assertIsDisplayed()
        ui.onNodeWithContentDescription("反撤销").assertIsDisplayed()
        ui.onAllNodesWithContentDescription("添加动作")[0].performClick()
        ui.onNodeWithTag("exercise-search").performTextInput("平板杠铃卧推")
        ui.waitUntil(15_000){ui.onAllNodesWithText("平板杠铃卧推").fetchSemanticsNodes().size>=2}
        ui.onAllNodesWithText("平板杠铃卧推")[1].performClick()
        ui.waitUntil(15_000){runBlocking{dao.allWorkoutExercises().isNotEmpty()}}
        ui.waitUntil(15_000){ui.onAllNodesWithText("添加一组").fetchSemanticsNodes().isNotEmpty()}
        ui.onAllNodesWithContentDescription("添加动作").assertCountEquals(1)
        ui.onNodeWithText("已保存到本机").assertDoesNotExist()
        ui.onNodeWithText("步长 2.5 kg").assertDoesNotExist()
        ui.onNodeWithText("平板杠铃卧推  0/0").performTouchInput{longClick()}
        ui.onNodeWithText("删除动作").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("与下一动作组成超级组").assertIsNotEnabled()
        ui.onNodeWithText("2.5 kg").performScrollTo().performClick()
        org.junit.Assert.assertEquals(homeViewport,ui.onNodeWithTag("page-viewport").fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithText("添加一组").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithContentDescription("输入重量 kg").fetchSemanticsNodes().isNotEmpty()}
        fun enterNumber(description:String,value:String) {
            ui.onNodeWithContentDescription(description).performScrollTo().performClick()
            ui.waitUntil(15_000){ui.onAllNodesWithTag("quick-number-input").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("quick-number-input").performTextReplacement(value)
            ui.onNodeWithText("完成").performClick()
            ui.waitUntil(15_000){ui.onAllNodesWithTag("quick-number-input").fetchSemanticsNodes().isEmpty()}
        }
        enterNumber("输入重量 kg","50")
        enterNumber("输入次数","8")
        ui.onNodeWithContentDescription("增加次数").performScrollTo().performClick()
        ui.waitUntil(15_000){runBlocking{dao.allSets().single().reps==9}}
        ui.onNodeWithContentDescription("完成第1组").performScrollTo().performClick()
        ui.waitUntil(15_000){runBlocking{dao.allSets().single().completed}}
        val completedId=runBlocking{dao.allSets().single().id}
        ui.waitUntil(15_000){ui.onAllNodesWithTag("completed-set-$completedId").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("左滑删除此组").assertDoesNotExist()
        ui.onNodeWithTag("completed-set-$completedId").performScrollTo().performTouchInput{
            swipe(androidx.compose.ui.geometry.Offset(width-1f,centerY),androidx.compose.ui.geometry.Offset(1f,centerY),350)
        }
        ui.onNodeWithText("删除这组记录？").assertIsDisplayed()
        ui.onNodeWithText("取消").performClick()
        org.junit.Assert.assertTrue(runBlocking{dao.trainingSet(completedId)!!.completed})
        ui.onNodeWithText("结束训练").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithContentDescription("查看训练详情").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("查看训练详情").performClick()
        ui.onNodeWithText("修改").assertIsDisplayed()
        ui.onNodeWithText("关闭").performClick()

        ui.onNodeWithContentDescription("饮食",useUnmergedTree=true).performClick()
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToNode(hasText("添加到早餐"))
        ui.onNodeWithText("添加到早餐",useUnmergedTree=true).performScrollTo().performClick()
        ui.onNodeWithTag("food-search").performTextInput("大米")
        ui.waitUntil(15_000){ui.onAllNodesWithText("大米").fetchSemanticsNodes().size>=2}
        ui.onAllNodesWithText("大米")[1].performClick()
        ui.waitUntil(15_000){runBlocking{dao.foodEntryCount()>0}}
        ui.onNodeWithText("关闭").performClick()
        val entryId=runBlocking{dao.allFoodEntries(Long.MIN_VALUE,Long.MAX_VALUE).single().id}
        ui.onNodeWithTag("food-name-$entryId",useUnmergedTree=true).performScrollTo()
        val nameBounds=ui.onNodeWithTag("food-name-$entryId",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot
        val gramsBounds=ui.onNodeWithContentDescription("食材重量").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("克数在名称右侧",gramsBounds.left>=nameBounds.right)
        org.junit.Assert.assertTrue("克数与名称同一行",gramsBounds.top<nameBounds.bottom&&gramsBounds.bottom>nameBounds.top)
        ui.onNodeWithContentDescription("食材重量").performScrollTo().assertHeightIsAtLeast(48.dp).performTextReplacement("150")
        ui.waitUntil(15_000){runBlocking{dao.allFoodEntries(Long.MIN_VALUE,Long.MAX_VALUE).single().grams==150.0}}
        ui.onNodeWithContentDescription("增加食材重量").performScrollTo().performClick()
        ui.waitUntil(15_000){runBlocking{dao.allFoodEntries(Long.MIN_VALUE,Long.MAX_VALUE).single().grams==160.0}}

        ui.onNodeWithContentDescription("身体",useUnmergedTree=true).performClick()
        ui.onNodeWithTag("body-weight").performScrollTo().performTextInput("80")
        ui.waitUntil(15_000){runBlocking{dao.bodyCount()>0}}

        ui.onNodeWithContentDescription("首页",useUnmergedTree=true).performClick()
        ui.onNodeWithContentDescription("设置",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodes(hasScrollToIndexAction(),useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("训练与摘要").performClick()
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToNode(hasText("包含每组的组时间"))
        ui.onNodeWithText("包含每组的组时间").assertIsDisplayed()
        val beforeGroupTime=runBlocking{SettingsRepository(ui.activity.applicationContext).settings.first().summaryIncludeGroupTime}
        ui.onNodeWithTag("setting-包含每组的组时间").performClick()
        ui.waitUntil(15_000){runBlocking{SettingsRepository(ui.activity.applicationContext).settings.first().summaryIncludeGroupTime==!beforeGroupTime}}
        ui.onNodeWithText("保存设置").assertDoesNotExist()
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToIndex(0)
        ui.onNodeWithText("数据与备份").performScrollTo().performClick()
        ui.onAllNodesWithText("数据与备份").onLast().assertIsDisplayed()
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToNode(hasText("导出 XLSX"))
        ui.onNodeWithText("导出 XLSX").assertIsDisplayed()
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToIndex(0)
        ui.onNodeWithText("维护与隐私").performScrollTo().performClick()
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToNode(hasText("隐私说明"))
        ui.onNodeWithText("隐私说明").assertIsDisplayed()
    }

    private fun awaitCopyPreview(){
        // This class uses a paused main looper. Drive Room's posted continuation before
        // checking the enabled semantics, including when the second dialog reopens.
        val main=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        ui.waitUntil(15_000){
            main.idle()
            ui.mainClock.advanceTimeByFrame()
            ui.onAllNodesWithText("来源 2 项",substring=true).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("来源 2 项",substring=true).assertExists()
        ui.onNodeWithText("追加").assertIsEnabled()
    }

    @Test fun quickFoodCopyUsesWholeDayAndPastDayCopiesToToday() {
        val repo=com.fitlog.offline.data.FitLogRepository((ui.activity.application as FitLogApplication).database)
        val today=java.time.LocalDate.now().toEpochDay()
        runBlocking{
            val food=repo.dao.searchFoods("",1).first()
            repo.addFood(today-1,"早餐",food,101.0);repo.addFood(today-1,"午餐",food,102.0)
            repo.addFood(today-2,"早餐",food,201.0);repo.addFood(today-2,"午餐",food,202.0)
        }
        val sources=runBlocking{repo.dao.allFoodEntries(today-2,today-1)}
        ui.onNodeWithContentDescription("饮食",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithContentDescription("前一天").fetchSemanticsNodes().isNotEmpty()}
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToNode(hasText("复制全天"))
        ui.onNodeWithText("复制全天").performScrollTo().performClick()
        ui.onNodeWithText("${java.time.LocalDate.ofEpochDay(today-1)} → ${java.time.LocalDate.ofEpochDay(today)} · 全天").assertIsDisplayed()
        awaitCopyPreview()
        ui.onNodeWithText("追加").performClick()
        ui.waitUntil(15_000){runBlocking{repo.dao.foodEntriesOnce(today).size==2}}
        org.junit.Assert.assertEquals(mapOf("早餐" to 101.0,"午餐" to 102.0),runBlocking{repo.dao.foodEntriesOnce(today).associate{it.meal to it.grams}})
        val app=ui.activity.application as FitLogApplication
        val writes=app.writeStore.queue("nutrition")
        runBlocking{writes.flush()}
        ui.waitUntil(15_000){ui.onAllNodes(hasContentDescription("撤销") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("撤销").performClick()
        runBlocking{writes.flush()}
        ui.waitUntil(15_000){runBlocking{repo.dao.foodEntriesOnce(today).isEmpty()}}
        // A committed database row can precede Room's UI notification. Wait for the
        // undo and the next day's subscription before opening the second preview.
        ui.waitUntil(15_000){ui.onAllNodes(hasContentDescription("重做") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToIndex(0)
        repeat(2){
            ui.onNodeWithContentDescription("前一天").performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            ui.waitForIdle()
        }
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToNode(hasText("复制全天"))
        ui.onNodeWithText("复制全天").performClick()
        ui.onNodeWithText("${java.time.LocalDate.ofEpochDay(today-2)} → ${java.time.LocalDate.ofEpochDay(today)} · 全天").assertIsDisplayed()
        awaitCopyPreview()
        ui.onNodeWithText("追加").performClick()
        ui.waitUntil(15_000){runBlocking{repo.dao.foodEntriesOnce(today).size==2}}
        org.junit.Assert.assertEquals(mapOf("早餐" to 201.0,"午餐" to 202.0),runBlocking{repo.dao.foodEntriesOnce(today).associate{it.meal to it.grams}})
        org.junit.Assert.assertEquals(sources,runBlocking{repo.dao.allFoodEntries(today-2,today-1)})
        ui.onNodeWithText("复制全天").assertIsDisplayed()
    }

    @Test fun lockScreenConsentEnablesNotificationAndLeavingEditorKeepsIt() {
        val app=ui.activity.application as FitLogApplication
        val settings=SettingsRepository(app)
        runBlocking{com.fitlog.offline.data.FitLogRepository(app.database).startWorkout(day=java.time.LocalDate.now().toEpochDay())}
        ui.onNodeWithContentDescription("训练",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithContentDescription("锁屏记录").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("锁屏记录").performClick()
        ui.onNodeWithText("取消").performClick()
        org.junit.Assert.assertFalse(runBlocking{settings.settings.first().trainingLockScreenEnabled})
        ui.onNodeWithContentDescription("锁屏记录").performClick()
        ui.onNodeWithText("开启／恢复").performClick()
        val manager=app.getSystemService(android.app.NotificationManager::class.java)
        ui.waitUntil(15_000){manager.activeNotifications.any{it.id==com.fitlog.offline.feature.training.TrainingNotifications.ID}}
        ui.onNodeWithContentDescription("首页",useUnmergedTree=true).performClick()
        org.junit.Assert.assertTrue(manager.activeNotifications.any{it.id==com.fitlog.offline.feature.training.TrainingNotifications.ID})
        runBlocking{settings.update(settings.settings.first().copy(trainingLockScreenEnabled=false))}
        ui.waitUntil(15_000){manager.activeNotifications.none{it.id==com.fitlog.offline.feature.training.TrainingNotifications.ID}}
    }

    @Test fun keepAwakeFollowsEditorSettingAndNeverHistoryPreview(){
        val app=ui.activity.application as FitLogApplication
        val repo=com.fitlog.offline.data.FitLogRepository(app.database)
        val preferences=SettingsRepository(app)
        runBlocking{repo.startWorkout(day=java.time.LocalDate.now().toEpochDay())}
        fun flag()=ui.activity.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON!=0
        fun expect(value:Boolean){ui.waitUntil(15_000){flag()==value}}
        ui.onNodeWithContentDescription("训练",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("添加第一个动作开始记录").fetchSemanticsNodes().isNotEmpty()};expect(true)
        ui.onNodeWithContentDescription("首页",useUnmergedTree=true).performClick();expect(false)
        ui.onNodeWithContentDescription("设置",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("个人与单位").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("训练与摘要").performScrollTo().performClick()
        ui.onNode(hasScrollToIndexAction(),useUnmergedTree=true).performScrollToNode(hasTestTag("setting-训练时屏幕常亮"))
        ui.onNodeWithTag("setting-训练时屏幕常亮").performClick()
        ui.waitUntil(15_000){runBlocking{!preferences.settings.first().trainingKeepScreenOn}}
        ui.onNodeWithContentDescription("训练",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("添加第一个动作开始记录").fetchSemanticsNodes().isNotEmpty()};expect(false)
        runBlocking{preferences.update(preferences.settings.first().copy(trainingKeepScreenOn=true))};expect(true)
        ui.onNodeWithText("结束训练").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithContentDescription("查看训练详情").fetchSemanticsNodes().isNotEmpty()};expect(false)
        ui.onNodeWithContentDescription("查看训练详情").performClick();expect(false)
        ui.onNodeWithText("修改").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("保存修改").fetchSemanticsNodes().isNotEmpty()};expect(true)
        ui.onNodeWithText("保存修改").performClick();expect(false)
    }

    @Test fun customMasterDataAndDeletedItemsAreReachable() {
        ui.waitUntil(20_000){ui.onAllNodesWithText("今天").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("训练",useUnmergedTree=true).performClick()
        ui.onNodeWithContentDescription("动作库",useUnmergedTree=true).performClick()
        ui.onNodeWithText("新增").performClick()
        ui.onNodeWithText("名称*").performTextInput("测试自定义动作")
        ui.onNodeWithText("保存").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("测试自定义动作").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("完成").performClick()

        ui.onNodeWithContentDescription("饮食",useUnmergedTree=true).performClick()
        ui.onNodeWithContentDescription("饮食工具",useUnmergedTree=true).performClick()
        ui.onNodeWithText("食材库").performClick()
        ui.onNodeWithText("新增").performClick()
        ui.onNodeWithText("名称*").performTextInput("测试自定义食材")
        ui.onNodeWithText("保存").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("测试自定义食材").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("已删除").assertExists()
    }

    @Test fun deletedDefaultTemplateIsNotRecreatedByInitialization() {
        val app=ui.activity.application as FitLogApplication
        runBlocking {
            val dao=app.database.dao()
            val template=dao.trainingTemplatesOnce().firstOrNull{it.builtIn}?:run{app.restoreDefaultTemplates();dao.trainingTemplatesOnce().first{it.builtIn}}
            try {
                dao.setTrainingTemplateDeleted(template.id,true)
                app.seed()
                check(dao.trainingTemplatesOnce().none{it.id==template.id})
                check(dao.allTrainingTemplatesOnce().single{it.id==template.id}.deleted)
            } finally {
                dao.setTrainingTemplateDeleted(template.id,false)
            }
        }
    }
}
