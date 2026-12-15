package com.fitlog.offline.feature.training

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One action per row, no ellipsis or destructive font shrinking. */
@Composable internal fun TrainingRecordLine(name:String,performance:String,modifier:Modifier=Modifier,compact:Boolean=false) {
    Row(modifier.fillMaxWidth().heightIn(min=if(compact)28.dp else 48.dp).padding(vertical=if(compact)2.dp else 4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        BoxWithConstraints(Modifier.weight(.56f)){
            val density=LocalDensity.current
            val width=with(density){maxWidth.roundToPx()}.coerceAtLeast(1)
            val measure=rememberTextMeasurer()
            val style=MaterialTheme.typography.titleMedium
            val size=remember(name,width,density.fontScale,style){
                (16 downTo 12).firstOrNull{size->!measure.measure(AnnotatedString(name),style.copy(fontSize=size.sp),maxLines=1,softWrap=false,constraints=Constraints(maxWidth=width)).hasVisualOverflow}?:12
            }
            Text(name,style=style.copy(fontSize=size.sp,lineHeight=(size+6).sp))
        }
        Text(performance,Modifier.weight(.44f),style=MaterialTheme.typography.bodyMedium)
    }
}
