@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class,androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.fitlog.offline.feature.training

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import com.fitlog.offline.domain.InteractionThresholds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.IntervalClock
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.domain.groupTimeText
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.*
import java.math.BigDecimal
import java.math.RoundingMode

internal fun preciseNumber(value:Double?)=value?.let{
    BigDecimal.valueOf(it).setScale(2,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}?:"—"

/** Visible ± symbols have full 48dp hit regions and one shared press/release implementation. */
@Composable internal fun RepeatAdjustButton(increase:Boolean,label:String,onAdjust:()->Unit) {
    val latest by rememberUpdatedState(onAdjust)
    val description=(if(increase)"增加" else "减少")+label
    Box(Modifier.size(48.dp).semantics(mergeDescendants=true){
        contentDescription=description;role=Role.Button
        onClick { latest();true }
    }.pointerInput(Unit){
        detectTapGestures(onPress={
            coroutineScope {
                var repeated=false
                val job=launch {
                    delay(400)
                    while(isActive){repeated=true;latest();delay(120)}
                }
                val released=tryAwaitRelease()
                job.cancelAndJoin()
                if(released&&!repeated)latest()
            }
        })
    },contentAlignment=Alignment.Center){Icon(if(increase)Icons.Default.Add else Icons.Default.Remove,null)}
}

@Composable internal fun QuickNumber(
    label:String,value:Double?,max:Double,
    onAdjust:(Int)->Unit,onValue:(Double?)->Unit,modifier:Modifier=Modifier,integer:Boolean=false
) {
    var inputOpen by rememberSaveable{mutableStateOf(false)}
    var raw by rememberSaveable{mutableStateOf("")}
    Column(modifier) {
        Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            RepeatAdjustButton(false,label){onAdjust(-1)}
            BoxWithConstraints(Modifier.weight(1f).height(48.dp).clickable{raw=value?.let{preciseNumber(it)}?:"";inputOpen=true}
                .semantics{contentDescription="输入$label";role=Role.Button},contentAlignment=Alignment.Center) {
                val density=LocalDensity.current
                // Only numeric readouts use a controlled visual size; input dialogs retain system scaling.
                CompositionLocalProvider(LocalDensity provides Density(density.density,1f)){
                    val measurer=rememberTextMeasurer()
                    val number=preciseNumber(value)
                    val style=MaterialTheme.typography.headlineSmall
                    val available=with(LocalDensity.current){maxWidth.toPx()}
                    val size=(24 downTo 8).firstOrNull{measurer.measure(AnnotatedString(number),style.copy(fontSize=it.sp),softWrap=false).size.width<=available}?:8
                    Text(number,Modifier.testTag("quick-value-$label"),style=style.copy(fontSize=size.sp),maxLines=1,softWrap=false,textAlign=TextAlign.Center)
                }
            }
            RepeatAdjustButton(true,label){onAdjust(1)}
        }
    }
    if(inputOpen) {
        val parsed=raw.toDoubleOrNull()
        val valid=raw.isEmpty()||(parsed!=null&&parsed.isFinite()&&parsed in 0.0..max&&(!integer||parsed%1.0==0.0))
        AlertDialog(onDismissRequest={inputOpen=false},title={Text(label)},text={
            Column {
                OutlinedTextField(raw,{next->
                    raw=next
                    val number=next.toDoubleOrNull()
                    if(next.isEmpty())onValue(null)
                    else if(number!=null&&number.isFinite()&&number in 0.0..max&&(!integer||number%1.0==0.0))onValue(number)
                },singleLine=true,isError=!valid,keyboardOptions=KeyboardOptions(keyboardType=if(integer)KeyboardType.Number else KeyboardType.Decimal),
                    modifier=Modifier.fillMaxWidth().testTag("quick-number-input"))
                if(!valid)Text("请输入 0–${preciseNumber(max)}${if(integer)" 的整数" else " 之间的数值"}",color=MaterialTheme.colorScheme.error)
                Text("有效输入自动保存；留空表示未记录",style=MaterialTheme.typography.bodySmall)
            }
        },confirmButton={TextButton({inputOpen=false},enabled=valid){Text("完成")}})
    }
}

@Composable internal fun TrainingWorkbench(
    model:TrainingWorkbenchViewModel,settings:UserSettings,
    onAdd:()->Unit,onEditWorkout:()->Unit,onFinish:suspend ()->Unit,
    toolbar:@Composable ()->Unit,
    hasUnitHeader:Boolean=true,
    unitHeader:@Composable (ExerciseDisplayGroup)->Unit,
    onUnitMenu:(ExerciseDisplayGroup)->Unit,
    setDetails:(TrainingSetEntity)->Unit,
    onDeleteRound:(TrainingSetRoundEntity)->Unit,
    onDelete:(TrainingSetEntity)->Unit
) {
    val state by model.state.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    var tick by remember{mutableIntStateOf(0)}
    LaunchedEffect(state.runtime?.anchorSetId,state.workout?.completed){
        if(state.workout?.completed==false)while(isActive){delay(1000);tick++}
    }
    val interval=model.interval(state.runtime).also { tick }
    var editedSet by rememberSaveable{mutableStateOf<Long?>(null)}
    var finishing by remember{mutableStateOf(false)}
    var finishError by remember{mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    var pending by remember{mutableStateOf<Map<Long,String>>(emptyMap())}
    val context=androidx.compose.ui.platform.LocalContext.current
    fun finish(confirmed:Set<Long>){
        if(finishing)return
        finishing=true
        scope.launch {
            try {
                pending=model.finish(confirmed)
                if(pending.isEmpty()){
                    if(model.newBests.isNotEmpty())android.widget.Toast.makeText(context,model.newBests.joinToString("，",limit=2),android.widget.Toast.LENGTH_LONG).show()
                    onFinish()
                }
            }catch(e:Exception){finishError=e.message}finally{finishing=false}
        }
    }
    if(pending.isNotEmpty())AlertDialog(onDismissRequest={pending=emptyMap()},title={Text("还有未完成的组")},
        text={Column(Modifier.verticalScroll(rememberScrollState())){
            Text("以下记录将保留，不计入训练量。")
            pending.values.forEach{Text(it)}
        }},confirmButton={TextButton({finish(pending.keys)},enabled=!finishing){Text("仍然结束")}},
        dismissButton={TextButton({pending=emptyMap()}){Text("继续训练")}})
    val group=state.selectedGroup
    val workout=state.workout
    val screenWidthPx=with(LocalDensity.current){LocalConfiguration.current.screenWidthDp.dp.toPx()}
    Scaffold(topBar={
        Column {
            com.fitlog.offline.ui.PageHeader(workout?.name?:"训练"){toolbar();IconButton(onEditWorkout){Icon(Icons.Default.Edit,"编辑训练资料")}}
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                val progress=state.groups.map{unit->state.sets.filter{s->(settings.showWarmup||s.setType!="热身组")&&unit.members.any{it.id==s.workoutExerciseId}}.groupBy{it.setIndex}.let{rounds->rounds.count{(_,rows)->rows.size==unit.members.size&&rows.all{it.completed}} to rounds.size}}
                val seconds=if(workout?.completed==true)workout.durationSeconds else workout?.let{((System.currentTimeMillis()-it.startedAt)/1000).coerceAtLeast(0)}
                Text((if(workout?.completed==true)"修改记录" else "进行中")+" · ${IntervalClock.format(seconds)} · ${progress.sumOf{it.first}}/${progress.sumOf{it.second}}组",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,maxLines=1)
                TextButton({finish(emptySet())},enabled=!finishing){Text(if(workout?.completed==true)"保存修改" else "结束训练")}
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                state.groups.forEach{unit->
                    val ids=unit.members.map{it.id}.toSet()
                    val rows=state.sets.filter{it.workoutExerciseId in ids&&(settings.showWarmup||it.setType!="热身组")}
                    val total=if(unit.members.size>1)rows.map{it.setIndex}.distinct().size else rows.size
                    val done=if(unit.members.size>1)rows.groupBy{it.setIndex}.count{(_,sets)->sets.size==unit.members.size&&sets.all{it.completed}} else rows.count{it.completed}
                    Surface(shape=MaterialTheme.shapes.small,color=if(group?.key==unit.key)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.testTag("training-unit-${unit.key}").combinedClickable(onClick={editedSet=null;model.selectUnit(unit.key)},onLongClick={onUnitMenu(unit)}).semantics { customActions=listOf(CustomAccessibilityAction("动作操作"){onUnitMenu(unit);true}) }) { Text("${if(unit.members.size>1)"超级组" else unit.members.first().exerciseNameSnapshot}  $done/$total",Modifier.padding(horizontal=16.dp,vertical=14.dp),style=MaterialTheme.typography.labelLarge) }
                }
                IconButton(onAdd){Icon(Icons.Default.Add,"添加动作")}
            }
        }
    },contentWindowInsets=WindowInsets(0,0,0,0)){padding->
        LazyColumn(Modifier.fillMaxSize().padding(padding),contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if(error!=null||finishError!=null)item {
                Text(error?:finishError.orEmpty(),color=MaterialTheme.colorScheme.error)
                TextButton({finishError=null;model.retry()}){Text("重试未保存操作")}
            }
            if(state.exercises.isEmpty())item{Text("添加第一个动作开始记录",Modifier.padding(vertical=32.dp))}
            if(group!=null) {
                if(hasUnitHeader)item{unitHeader(group)}
                val canonical=group.members.last().id
                val representatives=state.selectedSets.filter{it.workoutExerciseId==canonical&&(settings.showWarmup||it.setType!="热身组")}.sortedBy{it.setIndex}
                val currentIndex=state.currentSet?.takeIf{settings.showWarmup||it.setType!="热身组"}?.setIndex?:representatives.firstOrNull{!it.completed}?.setIndex
                items(representatives,key={it.id}){set->
                    val round=state.selectedSets.filter{it.setIndex==set.setIndex}
                    val completed=round.all{it.completed}
                    val current=!completed&&set.setIndex==currentIndex
                    val expanded=current||editedSet==set.id
                    val snapshot=round.mapNotNull{it.groupTimeSeconds}.lastOrNull()
                    val swipe=rememberSwipeToDismissBoxState(
                        confirmValueChange={value->if(value==SwipeToDismissBoxValue.EndToStart)onDelete(set);false},
                        positionalThreshold={InteractionThresholds.destructiveSwipe(screenWidthPx)}
                    )
                    SwipeToDismissBox(swipe,enableDismissFromStartToEnd=false,backgroundContent={
                        Box(Modifier.fillMaxSize())
                    }) {
                    Surface(color=if(current)MaterialTheme.colorScheme.primaryContainer.copy(alpha=.35f)else MaterialTheme.colorScheme.surface,
                        shape=MaterialTheme.shapes.medium,modifier=Modifier.fillMaxWidth().animateContentSize()) {
                        Column(Modifier.padding(horizontal=if(expanded)0.dp else 8.dp,vertical=4.dp)) {
                            if(!expanded) {
                                Column(Modifier.fillMaxWidth().testTag("completed-set-${set.id}").clickable{editedSet=set.id}.padding(horizontal=4.dp)){
                                    Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
                                        Text("${set.setIndex.toString().padStart(2,'0')} · ${if(group.members.size>1)"超级组" else set.setType}",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                                        Text("间隔 ${snapshot.groupTimeText()}",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                        Checkbox(completed,{model.complete(set.id,it,settings.showWarmup)},Modifier.semantics{contentDescription="完成第${set.setIndex}${if(group.members.size>1)"轮" else "组"}"})
                                    }
                                    round.sortedBy{row->group.members.indexOfFirst{it.id==row.workoutExerciseId}}.forEach{row->
                                        val exercise=group.members.first{it.id==row.workoutExerciseId}
                                        CompletedActionLine(row,exercise,settings,model)
                                    }
                                }
                            }else {
                                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                    val title="${set.setIndex.toString().padStart(2,'0')}  ${if(group.members.size>1)"超级组" else set.setType}${if(current)" · 当前组" else ""}"
                                    if(current)Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                                    else TextButton({editedSet=null},Modifier.weight(1f)){Text(title)}
                                    Text(if(current&&workout?.completed==false) {
                                        if(interval.clockChanged)"时钟已变化"else "组间歇 ${IntervalClock.format(interval.seconds)}"
                                    }else "组间隔 ${snapshot.groupTimeText()}",style=MaterialTheme.typography.labelMedium,
                                        color=if(current)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    Checkbox(completed,{model.complete(set.id,it,settings.showWarmup)},Modifier.semantics{contentDescription="完成第${set.setIndex}${if(group.members.size>1)"轮" else "组"}"})
                                }
                                round.sortedBy{row->group.members.indexOfFirst{it.id==row.workoutExerciseId}}.forEach{row->
                                    val exercise=group.members.first{it.id==row.workoutExerciseId}
                                    if(group.members.size>1)Text(exercise.exerciseNameSnapshot,style=MaterialTheme.typography.titleSmall)
                                    val legacy=if(row.setType=="超级组")remember(row.id){model.rounds(row.id)}.collectAsStateWithLifecycle(emptyList()).value.isNotEmpty()else false
                                    if(legacy||row.setType in listOf("递增组","递减组"))WorkbenchRounds(row,exercise,settings,model,onDeleteRound)
                                    else {
                                        val key=exercise.exerciseId?:group.key
                                        val step=settings.weightSteps[key]?:2.5
                                        WorkbenchInputs(row,exercise,settings,model,step)
                                    }
                                }
                                Row {
                                    TextButton({setDetails(set)}){Text("组详情")}
                                    TextButton({onDelete(set)}){Text(if(group.members.size>1)"删除本轮" else "删除此组")}
                                }
                            }
                        }
                    }
                    }
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                }
                if(representatives.isNotEmpty()&&representatives.all{it.completed})item{Text("此动作已完成，可在上方选择下一动作或添加一组",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)}
                item {
                    TextButton({if(group.members.size>1)model.addRound(requireNotNull(group.members.first().supersetGroupId))else model.addSet(group.members.first().id)}){
                        Icon(Icons.Default.Add,null);Text(if(group.members.size>1)"添加一轮" else "添加一组")
                    }
                }
            }
        }
    }
}

@Composable private fun WorkbenchInputs(set:TrainingSetEntity,exercise:WorkoutExerciseEntity,settings:UserSettings,model:TrainingWorkbenchViewModel,stepKg:Double) {
    val bodyweight=exercise.bodyweightSnapshot?: (exercise.recordTypeSnapshot=="自重×次数")
    val weightLabel=when {exercise.weightedSnapshot==true->"额外负重";exercise.perSideSnapshot==true->"每侧重量";else->"重量"}
    val weightControl:@Composable (Modifier)->Unit={modifier->
        QuickNumber("$weightLabel ${settings.weightUnit}",set.weightKg?.let{UnitConversions.weightFromKg(it,settings.weightUnit)},max=UnitConversions.weightFromKg(2000.0,settings.weightUnit),
            onAdjust={model.adjustWeight(set.id,it*stepKg)},onValue={model.setWeight(set.id,it?.let{v->UnitConversions.weightToKg(v,settings.weightUnit)})},modifier=modifier)
    }
    val repsControl:@Composable (Modifier)->Unit={modifier->
        QuickNumber("次数",set.reps?.toDouble(),integer=true,max=1000.0,onAdjust={model.adjustReps(set.id,it)},onValue={model.setReps(set.id,it?.toInt())},modifier=modifier)
    }
    QuickInputRow{
        if(!bodyweight)weightControl(Modifier.weight(1f));repsControl(Modifier.weight(1f))
    }
}

@Composable private fun WorkbenchRounds(set:TrainingSetEntity,exercise:WorkoutExerciseEntity,settings:UserSettings,model:TrainingWorkbenchViewModel,onDelete:(TrainingSetRoundEntity)->Unit) {
    val rounds by remember(set.id){model.rounds(set.id)}.collectAsStateWithLifecycle(emptyList())
    val bodyweight=exercise.bodyweightSnapshot?: (exercise.recordTypeSnapshot=="自重×次数")
    val step=settings.weightSteps[exercise.exerciseId?:"exercise-${exercise.id}"]?:2.5
    rounds.forEach{round->key(round.id){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text("第 ${round.roundIndex} 轮",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
            if(rounds.size>1)IconButton({onDelete(round)}){Icon(Icons.Default.Close,"删除第${round.roundIndex}轮")}
        }
        Column {
            val weight:@Composable (Modifier)->Unit={m->QuickNumber("轮次重量 ${settings.weightUnit}",round.weightKg?.let{UnitConversions.weightFromKg(it,settings.weightUnit)},max=UnitConversions.weightFromKg(2000.0,settings.weightUnit),onAdjust={model.adjustRoundWeight(round.id,it*step)},onValue={model.setRoundWeight(round.id,it?.let{v->UnitConversions.weightToKg(v,settings.weightUnit)})},modifier=m)}
            val reps:@Composable (Modifier)->Unit={m->QuickNumber("轮次次数",round.reps?.toDouble(),integer=true,max=1000.0,onAdjust={model.adjustRoundReps(round.id,it)},onValue={model.setRoundReps(round.id,it?.toInt())},modifier=m)}
            QuickInputRow{if(!bodyweight)weight(Modifier.weight(1f));reps(Modifier.weight(1f))}
        }
    }}
    TextButton({model.addSetRound(set.id)}){Text("增加一轮")}
}

@Composable private fun CompletedActionLine(set:TrainingSetEntity,exercise:WorkoutExerciseEntity,settings:UserSettings,model:TrainingWorkbenchViewModel){
    val rounds by remember(set.id){model.rounds(set.id)}.collectAsStateWithLifecycle(emptyList())
    val bodyweight=exercise.bodyweightSnapshot?: (exercise.recordTypeSnapshot=="自重×次数")
    fun score(weight:Double?,reps:Int?):String {
        val load=if(bodyweight)"自重"else (if(set.perSideWeight||exercise.perSideSnapshot==true)"每侧 " else "")+preciseNumber(weight?.let{UnitConversions.weightFromKg(it,settings.weightUnit)})+" ${settings.weightUnit}"
        return "$load × ${reps?:"—"}次"
    }
    val value=if(set.setType in listOf("递增组","递减组","超级组")&&rounds.isNotEmpty())rounds.joinToString("\n"){"第${it.roundIndex}轮 · ${score(it.weightKg,it.reps)}"}else score(set.weightKg,set.reps)
    TrainingRecordLine(exercise.exerciseNameSnapshot,value,Modifier.testTag("completed-action-${set.id}"),compact=true)
}

@Composable internal fun QuickInputRow(content:@Composable RowScope.()->Unit){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom,content=content)}
