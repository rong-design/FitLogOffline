package com.fitlog.offline

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.fitlog.offline.data.LookupTypes
import com.fitlog.offline.settings.SettingsRepository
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

    @Test fun createWorkoutFoodBodyAndOpenDataTools() {
        ui.waitUntil(20_000){ui.onAllNodesWithText("今天").fetchSemanticsNodes().isNotEmpty()}

        ui.onNodeWithContentDescription("训练",useUnmergedTree=true).performClick()
        ui.onNodeWithContentDescription("开始空白训练").performClick()
        ui.waitUntil(30_000){ui.onAllNodesWithText("训练部位（可多选）",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        val dao=(ui.activity.application as FitLogApplication).database.dao()
        val workoutPart=runBlocking{dao.lookupOptionsOnce(LookupTypes.TRAINING_PART).first{!it.deleted}.name}
        ui.waitUntil(30_000){ui.onAllNodesWithTag("workout-part-$workoutPart",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("workout-part-$workoutPart",useUnmergedTree=true).performClick()
        ui.onNodeWithText("开始").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithText("添加第一个动作开始记录").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("撤销").assertIsDisplayed()
        ui.onNodeWithContentDescription("反撤销").assertIsDisplayed()
        ui.onNodeWithContentDescription("添加动作").performClick()
        ui.onNodeWithTag("exercise-search").performTextInput("平板杠铃卧推")
        ui.waitUntil(15_000){ui.onAllNodesWithText("平板杠铃卧推").fetchSemanticsNodes().size>=2}
        ui.onAllNodesWithText("平板杠铃卧推")[1].performClick()
        ui.waitUntil(15_000){runBlocking{dao.allWorkoutExercises().isNotEmpty()}}
        ui.waitUntil(15_000){ui.onAllNodesWithText("添加一组").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("添加一组").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithTag("set-weight").fetchSemanticsNodes().isNotEmpty()}
        ui.onAllNodesWithTag("set-weight")[0].performTextInput("50")
        ui.onAllNodesWithTag("set-reps")[0].performTextInput("8")
        ui.onNodeWithText("结束训练").performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithContentDescription("查看训练详情").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("查看训练详情").performClick()
        ui.onNodeWithText("修改").assertIsDisplayed()
        ui.onNodeWithText("关闭").performClick()

        ui.onNodeWithContentDescription("饮食",useUnmergedTree=true).performClick()
        ui.waitUntil(15_000){ui.onAllNodesWithContentDescription("添加到早餐",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithContentDescription("添加到早餐",useUnmergedTree=true).performClick()
        ui.onNodeWithTag("food-search").performTextInput("大米")
        ui.waitUntil(15_000){ui.onAllNodesWithText("大米").fetchSemanticsNodes().size>=2}
        ui.onAllNodesWithText("大米")[1].performClick()
        ui.waitUntil(15_000){runBlocking{dao.foodEntryCount()>0}}
        ui.onNodeWithText("关闭").performClick()

        ui.onNodeWithContentDescription("身体",useUnmergedTree=true).performClick()
        ui.onNodeWithTag("body-weight").performTextInput("80")
        ui.waitUntil(15_000){runBlocking{dao.bodyCount()>0}}

        ui.onNodeWithContentDescription("首页",useUnmergedTree=true).performClick()
        ui.onNodeWithContentDescription("设置",useUnmergedTree=true).performClick()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("包含每组的组时间"))
        ui.onNodeWithText("包含每组的组时间").assertIsDisplayed()
        val beforeGroupTime=runBlocking{SettingsRepository(ui.activity.applicationContext).settings.first().summaryIncludeGroupTime}
        ui.onNodeWithTag("setting-包含每组的组时间").performClick()
        ui.waitUntil(15_000){runBlocking{SettingsRepository(ui.activity.applicationContext).settings.first().summaryIncludeGroupTime==!beforeGroupTime}}
        ui.onNodeWithText("保存设置").assertDoesNotExist()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("数据与备份"))
        ui.onNodeWithText("数据与备份").assertIsDisplayed()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("导出 XLSX"))
        ui.onNodeWithText("导出 XLSX").assertIsDisplayed()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("隐私说明"))
        ui.onNodeWithText("隐私说明").assertIsDisplayed()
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
        ui.onNodeWithContentDescription("食材库",useUnmergedTree=true).performClick()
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
