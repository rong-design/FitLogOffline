package com.fitlog.offline

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.fitlog.offline.feature.training.RepeatAdjustButton
import com.fitlog.offline.feature.training.QuickNumber
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
@LooperMode(LooperMode.Mode.PAUSED)
class QuickAdjustUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun narrowLargeTextKeepsControlsReachableAndNumberInputWorks() {
        var value=99.5
        ui.setContent{CompositionLocalProvider(LocalDensity provides Density(1f,1.8f)){MaterialTheme{Column(Modifier.width(280.dp)){
            QuickNumber("重量 kg",99.5,2000.0,{}, {value=it?:0.0})
            QuickNumber("次数",10.0,1000.0,{}, {},integer=true)
        }}}}
        ui.onNodeWithContentDescription("增加重量 kg").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        ui.onNodeWithContentDescription("减少次数").assertIsDisplayed().assertWidthIsAtLeast(48.dp)
        ui.onNodeWithContentDescription("输入重量 kg").performClick()
        ui.onNodeWithTag("quick-number-input").performTextReplacement("100.5")
        ui.onNodeWithText("完成").assertIsDisplayed().performClick()
        ui.runOnIdle{assertEquals(100.5,value,0.0)}
    }

    @Test fun tapAdjustsExactlyOnce() {
        val count=AtomicInteger()
        ui.setContent{MaterialTheme{RepeatAdjustButton(true,"次数"){count.incrementAndGet()}}}
        ui.onNodeWithContentDescription("增加次数").performClick()
        ui.runOnIdle{assertEquals(1,count.get())}
    }

    @Test fun holdRepeatsAndReleaseStopsFurtherAdjustments() {
        val count=AtomicInteger()
        ui.setContent{MaterialTheme{RepeatAdjustButton(true,"次数"){count.incrementAndGet()}}}
        ui.mainClock.autoAdvance=false
        val button=ui.onNodeWithContentDescription("增加次数")
        button.performTouchInput{down(center)}
        ui.mainClock.advanceTimeBy(1000)
        assertTrue("长按必须产生多次调整",count.get()>=2)
        button.performTouchInput{up()}
        ui.mainClock.advanceTimeBy(32)
        val released=count.get()
        ui.mainClock.advanceTimeBy(1000)
        assertEquals("松手后不得继续调整",released,count.get())
    }
}
