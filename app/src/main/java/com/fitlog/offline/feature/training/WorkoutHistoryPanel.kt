package com.fitlog.offline.feature.training

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.*
import java.time.LocalDate

/** The viewport bounds the panel; only records scroll, never the close/edit controls. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun WorkoutHistoryPanel(
    workout:WorkoutEntity,exercises:List<WorkoutExerciseEntity>,sets:List<TrainingSetEntity>,rows:List<TrainingRecordRow>,
    onClose:()->Unit,onSaveTemplate:()->Unit,onModify:()->Unit,weightUnit:String="kg",onCopy:(()->Unit)?=null
) {
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxWidth().fillMaxHeight(.94f).padding(horizontal=12.dp,vertical=8.dp).testTag("workout-history-panel"),shape=MaterialTheme.shapes.large){
            Column(Modifier.padding(horizontal=16.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(workout.name,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                    TextButton(onClose){Text("关闭")}
                }
                val formal=TrainingCalculations.formalDurationSeconds(workout,sets)
                Text("${LocalDate.ofEpochDay(workout.dateEpochDay)} · ${exercises.size} 动作 · ${sets.size} 组",style=MaterialTheme.typography.bodySmall)
                Text("总时长 ${workout.durationSeconds/60} 分钟 · 正式 ${formal?.div(60)?.let{"$it 分钟"}?:"暂无"}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.padding(vertical=8.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("workout-history-records"),contentPadding=PaddingValues(bottom=8.dp)){
                    if(workout.notes.isNotBlank())item{Text(workout.notes,style=MaterialTheme.typography.bodyMedium)}
                    if(exercises.isEmpty())item{Text("本次训练没有动作记录")}
                    exerciseDisplayGroups(exercises).forEach{group->
                        val superSet=group.members.size>1
                        val records=rows.filter{row->group.members.any{it.id==row.workoutExerciseId}}
                        item(key=group.key){
                            Text(if(superSet)"超级组 · ${group.members.size} 个动作" else group.members.first().exerciseNameSnapshot,style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(top=8.dp,bottom=4.dp))
                            if(records.isEmpty())Text("尚未记录",style=MaterialTheme.typography.bodySmall)
                        }
                        records.groupBy{it.setIndex}.forEach{(index,round)->
                            item(key="${group.key}-$index"){
                                Column(Modifier.fillMaxWidth().testTag("history-record-${group.key}-$index").padding(vertical=3.dp)){
                                    val label="$index · ${round.first().setType}${if(round.all{it.completed})"" else " · 未完成"}"
                                    val time=round.mapNotNull{it.groupTimeSeconds}.lastOrNull()?.let{"${it}秒"}?:"—"
                                    if(superSet){
                                        RecordSummary(label,"组时间 $time")
                                        group.members.forEach{member->
                                            val values=round.filter{it.workoutExerciseId==member.id}
                                            TrainingRecordLine(member.exerciseNameSnapshot,values.joinToString("\n"){(if(values.size>1)"第${it.roundIndex}轮 · " else "")+it.performanceText(member.recordTypeSnapshot=="自重×次数",weightUnit)}.ifBlank{"尚未记录"},compact=true)
                                        }
                                    }else{
                                        val repsOnly=group.members.first().recordTypeSnapshot=="自重×次数"
                                        val performance=round.joinToString("\n"){(if(round.size>1)"第${it.roundIndex}轮 · " else "")+it.performanceText(repsOnly,weightUnit)}
                                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                                            Text("$label · $performance",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                                            Text("组时间 $time",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                        item(key="${group.key}-divider"){HorizontalDivider(Modifier.padding(vertical=4.dp))}
                    }
                }
                HorizontalDivider()
                FlowRow(Modifier.fillMaxWidth().testTag("workout-history-actions"),horizontalArrangement=Arrangement.End){
                    onCopy?.let{TextButton(it){Text("复制摘要")}}
                    TextButton(onSaveTemplate){Text("保存为模板")}
                    TextButton(onModify){Text("修改")}
                }
            }
        }
    }
}

@Composable private fun RecordSummary(label:String,time:String){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(time,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
