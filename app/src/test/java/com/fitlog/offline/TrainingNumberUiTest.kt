package com.fitlog.offline

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.*
import com.fitlog.offline.feature.training.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28],qualifiers="w411dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrainingNumberUiTest {
    @get:Rule val ui=createComposeRule()
    @Test fun valuesStayCompleteSideBySideAcrossWidthsAndFontScales(){
        var width by mutableStateOf(320)
        var scale by mutableStateOf(1f)
        var number by mutableStateOf(22.5)
        ui.setContent{CompositionLocalProvider(LocalDensity provides Density(1f,scale)){MaterialTheme{
            Box(Modifier.width(width.dp).padding(horizontal=16.dp)){
                QuickInputRow{
                    QuickNumber("重量 kg",number,5000.0,{}, {},Modifier.weight(1f))
                    QuickNumber("次数",999.0,1000.0,{}, {},Modifier.weight(1f),integer=true)
                }
            }
        }}}
        for(w in listOf(320,360,411))for(f in listOf(1f,1.3f,1.8f))for(n in listOf(22.5,99.5,999.0,100.5,4409.25)){
            ui.runOnIdle{width=w;scale=f;number=n}
            val results=mutableListOf<TextLayoutResult>()
            ui.onNodeWithTag("quick-value-重量 kg",useUnmergedTree=true).performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(results)}
            assertEquals(preciseNumber(n),results.single().layoutInput.text.text)
            val layout=results.single()
            val context="$w / $f / $n: $layout"
            // Native glyph metrics can differ from rounded layout bounds by a fraction of a pixel.
            assertFalse(context,layout.multiParagraph.didExceedMaxLines)
            assertTrue(context,layout.getLineRight(0)-layout.getLineLeft(0)<=layout.size.width+1f)
            assertTrue(context,layout.multiParagraph.height<=layout.size.height+1f)
            val weight=ui.onNodeWithContentDescription("输入重量 kg").fetchSemanticsNode().boundsInRoot
            val reps=ui.onNodeWithContentDescription("输入次数").fetchSemanticsNode().boundsInRoot
            assertEquals(weight.top,reps.top,.5f);assertTrue(reps.left>weight.right)
            listOf("减少重量 kg","增加重量 kg","输入重量 kg","输入次数","增加次数","减少次数").forEach{
                ui.onNodeWithContentDescription(it).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            }
        }
    }
}
