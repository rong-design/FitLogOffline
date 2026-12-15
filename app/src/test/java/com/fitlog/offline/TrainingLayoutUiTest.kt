package com.fitlog.offline

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.*
import com.fitlog.offline.data.WorkoutExerciseEntity
import com.fitlog.offline.feature.training.*
import com.fitlog.offline.ui.PageHeader
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
@LooperMode(LooperMode.Mode.PAUSED)
class TrainingLayoutUiTest {
    @get:Rule val ui=createComposeRule()
    private fun unit(id:Long,members:Int=1)=ExerciseDisplayGroup("unit-$id",(0 until members).map{i->
        WorkoutExerciseEntity(id=id*10+i,workoutId=1,exerciseId=null,orderIndex=id.toInt(),exerciseNameSnapshot="动作$id-$i",muscleSnapshot="胸",recordTypeSnapshot="重量×次数",supersetGroupId=if(members>1)"group-$id" else null)
    })
    @Test fun compactHeaderKeepsActionTouchTargetAtLargeFontAndNarrowWidth(){
        ui.setContent{CompositionLocalProvider(LocalDensity provides Density(1f,1.8f)){MaterialTheme{Column(Modifier.width(280.dp)){
            PageHeader("身体与恢复"){IconButton({}){Icon(Icons.Default.Settings,"设置")}}
        }}}}
        ui.onNodeWithTag("page-header").assertHeightIsEqualTo(56.dp)
        ui.onNodeWithContentDescription("设置").assertIsDisplayed().assertTouchHeightIsEqualTo(48.dp).assertTouchWidthIsEqualTo(48.dp)
        val title=ui.onNodeWithText("身体与恢复").fetchSemanticsNode().boundsInRoot
        val button=ui.onNodeWithContentDescription("设置").fetchSemanticsNode().boundsInRoot
        assertTrue(title.right<=button.left)
    }
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun longActionNamesWrapWithoutEllipsisOrSubTwelvePointText(){
        val name="站姿单侧绳索交叉下拉与肩胛控制超长动作名称"
        ui.setContent{CompositionLocalProvider(LocalDensity provides Density(1f,1.8f)){MaterialTheme{Column(Modifier.width(280.dp)){
            TrainingRecordLine(name,"每侧 27.5 kg × 12次")
            TrainingRecordLine("引体向上","自重 × 10次")
        }}}}
        val result=mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(name).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult){it(result)}
        assertTrue(result.single().layoutInput.style.fontSize.value>=12)
        assertTrue(result.single().lineCount>1)
        assertFalse(result.single().hasVisualOverflow)
        val first=ui.onNodeWithText(name).fetchSemanticsNode().boundsInRoot
        val next=ui.onNodeWithText("引体向上").fetchSemanticsNode().boundsInRoot
        assertTrue(next.top>=first.bottom)
        ui.onNodeWithText("每侧 27.5 kg × 12次").assertIsDisplayed()
    }
    @Test fun arrowsSaveImmediatelyAndKeepSupersetWhole(){
        val initial=listOf(unit(1),unit(2,3),unit(3))
        var groups by mutableStateOf(initial)
        var calls=0
        ui.setContent{MaterialTheme{WorkoutSortSheet(groups,false,null,{}){expected,target->
            assertEquals(groups.map{it.members.map{m->m.id}},expected)
            groups=target.map{ids->groups.single{it.members.map{m->m.id}==ids}};calls++
        }}}
        ui.onNodeWithContentDescription("上移1").assertIsNotEnabled()
        ui.onNodeWithContentDescription("下移3").assertIsNotEnabled()
        ui.onNodeWithContentDescription("上移2").performClick()
        ui.runOnIdle{assertEquals(listOf(initial[1],initial[0],initial[2]),groups);assertEquals(1,calls)}
        ui.onNodeWithContentDescription("下移1").performClick()
        ui.runOnIdle{assertEquals(initial,groups);assertEquals(2,calls)}
    }
    @Test fun handleDragSavesOnceAndEdgeScrollReachesOffscreenUnits(){
        val initial=(1L..18L).map{unit(it,if(it==1L)3 else 1)}
        var groups by mutableStateOf(initial)
        var calls=0
        ui.setContent{MaterialTheme{WorkoutSortSheet(groups,false,null,{}){expected,target->
            assertEquals(initial.map{it.members.map{m->m.id}},expected)
            groups=target.map{ids->initial.single{it.members.map{m->m.id}==ids}};calls++
        }}}
        ui.waitForIdle()
        val list=ui.onNodeWithTag("workout-sort-list")
        val bounds=list.fetchSemanticsNode().boundsInRoot
        val handle=ui.onNodeWithTag("sort-handle-unit-1",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot
        ui.mainClock.autoAdvance=false
        list.performTouchInput{down(handle.center-bounds.topLeft)}
        ui.mainClock.advanceTimeBy(700)
        list.performTouchInput{moveTo(Offset(24f,bounds.height-12f))}
        ui.mainClock.advanceTimeBy(2500)
        list.performTouchInput{up()}
        ui.mainClock.autoAdvance=true
        ui.waitForIdle()
        ui.runOnIdle{
            assertEquals(1,calls)
            assertTrue("drag must pass initially visible rows",groups.indexOf(initial.first())>5)
            assertEquals(initial.size,groups.size)
            assertEquals(initial.first().members,groups.single{it.key==initial.first().key}.members)
        }
    }
}
