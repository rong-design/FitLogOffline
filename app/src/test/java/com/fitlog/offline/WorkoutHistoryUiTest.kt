package com.fitlog.offline

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.TrainingRecordRows
import com.fitlog.offline.feature.training.WorkoutHistoryPanel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28],qualifiers="w320dp-h480dp")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkoutHistoryUiTest {
    @get:Rule val ui=createComposeRule()
    private fun show(scale:Float){
        val w=WorkoutEntity(1,100,1000,endedAt=500000,durationSeconds=499,name="练胸日")
        val exercises=(1L..6).map{WorkoutExerciseEntity(it,1,null,it.toInt(),if(it==6L)"超级组末动作" else "完整动作$it","胸","重量×次数",if(it>=5)"super" else null)}
        val sets=exercises.flatMap{e->(1..6).map{i->TrainingSetEntity(e.id*100+i,e.id,i,weightKg=40.0,reps=10,completed=true,groupTimeSeconds=60)}}
        val rows=TrainingRecordRows.build(listOf(w),exercises,sets,emptyList())
        ui.setContent{CompositionLocalProvider(LocalDensity provides Density(1f,scale)){MaterialTheme{
            WorkoutHistoryPanel(w,exercises,sets,rows,{closed++},{saved++},{modified++})
        }}}
    }
    private var closed=0;private var saved=0;private var modified=0
    @Test fun smallWindowKeepsAllActionsVisibleAndDenseRecordsReachable(){
        show(1f)
        ui.onNodeWithText("关闭").assertIsDisplayed()
        ui.onNodeWithText("保存为模板").assertIsDisplayed()
        ui.onNodeWithText("修改").assertIsDisplayed()
        ui.onAllNodesWithText("完整动作1").assertCountEquals(1)
        ui.onNodeWithTag("history-record-exercise-1-4").assertIsDisplayed()
        verifyLastAndActions()
    }
    @Test fun largeFontStillScrollsToLastSupersetWithFooterOutsideScroll(){show(1.8f);verifyLastAndActions()}
    private fun verifyLastAndActions(){
        val list=ui.onNodeWithTag("workout-history-records")
        list.performScrollToNode(hasTestTag("history-record-superset-super-6"))
        ui.onNode(hasText("超级组末动作") and hasAnyAncestor(hasTestTag("history-record-superset-super-6")),useUnmergedTree=true).assertIsDisplayed()
        val last=ui.onNodeWithTag("history-record-superset-super-6").fetchSemanticsNode().boundsInRoot
        val footer=ui.onNodeWithTag("workout-history-actions").fetchSemanticsNode().boundsInRoot
        assertTrue("records must not cover footer",last.bottom<=footer.top+1f)
        ui.onNodeWithText("保存为模板").performClick();ui.onNodeWithText("修改").performClick();ui.onNodeWithText("关闭").performClick()
        assertEquals(1,saved);assertEquals(1,modified);assertEquals(1,closed)
    }
}
