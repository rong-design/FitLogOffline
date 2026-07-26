@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.fitlog.offline.feature.training

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.domain.TrainingCalculations
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private fun WorkoutEntity.matchesTrainingPart(part:String):Boolean {
    val aliases=when(part) {
        "胸部" -> listOf("胸部","胸")
        "肩部" -> listOf("肩部","肩")
        "背部" -> listOf("背部","背")
        "腿部" -> listOf("腿部","腿","股四头","臀腿","腘绳肌","臀")
        "手臂" -> listOf("手臂","二头","三头","肱二头","肱三头")
        else -> listOf(part)
    }
    return aliases.any{bodyParts.contains(it)}
}

@Composable
fun TrainingFeature(app:FitLogApplication){
    val repo=remember{FitLogRepository(app.database)};val dao=repo.dao;val scope=rememberCoroutineScope();val settings by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings())
    val history by dao.workouts(200).collectAsStateWithLifecycle(emptyList());val performances by dao.recentWorkoutPerformances(200).collectAsStateWithLifecycle(emptyList());val partOptions by dao.lookupOptions(LookupTypes.TRAINING_PART).collectAsStateWithLifecycle(emptyList());var active by remember{mutableStateOf<WorkoutEntity?>(null)};var detailWorkout by remember{mutableStateOf<WorkoutEntity?>(null)};var deleteWorkout by remember{mutableStateOf<WorkoutEntity?>(null)};var selectedParts by remember{mutableStateOf<Set<String>>(emptySet())}
    var manage by remember{mutableStateOf(false)};var manageParts by remember{mutableStateOf(false)};var templates by remember{mutableStateOf(false)};var addExercise by remember{mutableStateOf(false)};var addBeforeIndex by remember{mutableStateOf<Int?>(null)};var createWorkout by remember{mutableStateOf(false)};var templateSource by remember{mutableStateOf<WorkoutEntity?>(null)};var templateName by remember{mutableStateOf("")}
    LaunchedEffect(history){active=withContext(Dispatchers.IO){dao.activeWorkout()}}
    val current=active
    if(current==null)Scaffold(floatingActionButtonPosition=FabPosition.Start,floatingActionButton={FloatingActionButton({createWorkout=true}){Icon(Icons.Default.Add,"开始空白训练")}}){pad->Column(Modifier.fillMaxSize().padding(pad)){
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){Text("训练",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.weight(1f));IconButton({manage=true}){Icon(Icons.AutoMirrored.Filled.List,"动作库")};IconButton({templates=true}){Icon(Icons.Default.ContentCopy,"训练模板")}}
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){FilterChip(selectedParts.isEmpty(),{selectedParts=emptySet()},{Text("全部")});partOptions.forEach{option->FilterChip(option.name in selectedParts,{selectedParts=if(option.name in selectedParts)selectedParts-option.name else selectedParts+option.name},{Text(option.name)})};IconButton({manageParts=true}){Icon(Icons.Default.Settings,"管理训练部位")}}
        Text("点击查看 · 长按复制 · 左滑删除",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(horizontal=16.dp,vertical=2.dp))
        val shown=history.filter{w->w.completed&&(selectedParts.isEmpty()||selectedParts.any(w::matchesTrainingPart))}
        if(shown.isEmpty())Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text(if(history.none{it.completed})"还没有训练记录，点击左下角开始。" else "没有符合筛选条件的训练记录")}
        else LazyColumn(contentPadding=PaddingValues(bottom=88.dp)){items(shown,key={it.id}){w->
            val p=performances.firstOrNull{it.workoutId==w.id}
            val dismiss=rememberSwipeToDismissBoxState(confirmValueChange={value->if(value==SwipeToDismissBoxValue.EndToStart)deleteWorkout=w;false})
            SwipeToDismissBox(state=dismiss,enableDismissFromStartToEnd=false,backgroundContent={Box(Modifier.fillMaxSize().padding(horizontal=20.dp),contentAlignment=Alignment.CenterEnd){Icon(Icons.Default.Delete,"左滑删除训练记录",tint=MaterialTheme.colorScheme.error)}},content={ListItem(headlineContent={Text(w.name,maxLines=2,overflow=TextOverflow.Ellipsis)},supportingContent={Column{Text("${LocalDate.ofEpochDay(w.dateEpochDay)} · 总时长 ${w.durationSeconds/60} 分钟");Text("正式 ${p?.formalDurationSeconds?.div(60)?.let{"$it 分钟"}?:"暂无"} · ${p?.workingSets?:0} 组 · ${p?.totalReps?:0} 次 · ${UnitConversions.oneDecimal(p?.volumeKg?:0.0)} kg",maxLines=1,overflow=TextOverflow.Ellipsis)}},modifier=Modifier.combinedClickable(onClick={detailWorkout=w},onLongClick={scope.launch{withContext(Dispatchers.IO){repo.duplicateWorkout(w.id,LocalDate.now().toEpochDay())};active=withContext(Dispatchers.IO){dao.activeWorkout()}}}),leadingContent={Icon(Icons.Default.FitnessCenter,null)},trailingContent={Icon(Icons.Default.ChevronRight,"查看训练详情")})});HorizontalDivider()
        }}
    }} else WorkoutEditor(current,repo,settings,isCompletedEdit=current.completed,onWorkoutUpdated={updated->active=updated},onAdd={addBeforeIndex=null;addExercise=true},onAddBefore={we->addBeforeIndex=we.orderIndex;addExercise=true},onFinish={scope.launch{withContext(Dispatchers.IO){if(current.completed)repo.saveWorkoutEdit(current.id)else repo.finishWorkout(current.id)};active=null}})
    if(addExercise&&current!=null)ExercisePicker(repo,onClose={addExercise=false;addBeforeIndex=null}){ex->scope.launch{withContext(Dispatchers.IO){repo.addExercise(current.id,ex.id,addBeforeIndex)};addExercise=false;addBeforeIndex=null}}
    if(createWorkout)WorkoutInfoDialog(null,dao,onClose={createWorkout=false}){draft->scope.launch{withContext(Dispatchers.IO){repo.startWorkout(draft.name,draft.bodyParts,draft.dateEpochDay,draft.notes,null)};active=withContext(Dispatchers.IO){dao.activeWorkout()};createWorkout=false}}
    if(manage)ExerciseManager(repo){manage=false}
    if(manageParts)LookupOptionsDialog(dao,LookupTypes.TRAINING_PART,"训练部位"){manageParts=false}
    if(templates)TemplateManager(repo,onClose={templates=false}){id->scope.launch{withContext(Dispatchers.IO){repo.applyTrainingTemplate(id,LocalDate.now().toEpochDay())};active=withContext(Dispatchers.IO){dao.activeWorkout()};templates=false}}
    detailWorkout?.let{workout->WorkoutDetailDialog(workout,dao,onClose={detailWorkout=null},onSaveTemplate={templateSource=workout;templateName=workout.name}){scope.launch{withContext(Dispatchers.IO){repo.beginWorkoutEdit(workout.id)};active=withContext(Dispatchers.IO){dao.activeWorkout()};detailWorkout=null}}}
    templateSource?.let{source->AlertDialog(onDismissRequest={templateSource=null},title={Text("保存为训练模板")},text={OutlinedTextField(templateName,{templateName=it},label={Text("模板名称*")},singleLine=true)},confirmButton={TextButton({scope.launch{withContext(Dispatchers.IO){repo.saveWorkoutAsTemplate(source.id,templateName)};templateSource=null}},enabled=templateName.isNotBlank()){Text("保存")}},dismissButton={TextButton({templateSource=null}){Text("取消")}})}
    deleteWorkout?.let{workout->AlertDialog(onDismissRequest={deleteWorkout=null},title={Text("删除训练记录？")},text={Text("${LocalDate.ofEpochDay(workout.dateEpochDay)} · ${workout.name}\n删除后无法撤销。")},confirmButton={TextButton({scope.launch{withContext(Dispatchers.IO){repo.deleteWorkout(workout.id)};deleteWorkout=null}}){Text("删除",color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton({deleteWorkout=null}){Text("取消")}})}
}

@Composable private fun WorkoutEditor(workout:WorkoutEntity,repo:FitLogRepository,settings:UserSettings,isCompletedEdit:Boolean,onWorkoutUpdated:(WorkoutEntity)->Unit,onAdd:()->Unit,onAddBefore:(WorkoutExerciseEntity)->Unit,onFinish:()->Unit){
    val exercises by repo.dao.workoutExercises(workout.id).collectAsStateWithLifecycle(emptyList());val scope=rememberCoroutineScope();val snack=remember{SnackbarHostState()};var editWorkout by remember{mutableStateOf(false)};val expandedActions=remember(workout.id){mutableStateMapOf<Long,Boolean>()}
    Scaffold(snackbarHost={SnackbarHost(snack)},floatingActionButton={Row(Modifier.fillMaxWidth().padding(start=32.dp),horizontalArrangement=Arrangement.SpaceBetween){SmallFloatingActionButton(onAdd){Icon(Icons.Default.Add,"添加动作")};ExtendedFloatingActionButton(onClick=onFinish){Icon(Icons.Default.Check,"完成");Spacer(Modifier.width(8.dp));Text(if(isCompletedEdit)"保存修改" else "结束训练")}}}){pad->
        LazyColumn(Modifier.padding(pad),contentPadding=PaddingValues(bottom=92.dp)){
            item{ListItem(headlineContent={Text("${LocalDate.ofEpochDay(workout.dateEpochDay)} · ${workout.bodyParts.ifBlank{"未设部位"}}")},supportingContent={Text(workout.notes.ifBlank{"可修改训练部位和备注"})},trailingContent={IconButton({editWorkout=true}){Icon(Icons.Default.Edit,"编辑训练资料")}})}
            if(exercises.isEmpty())item{Box(Modifier.fillMaxWidth().height(180.dp),contentAlignment=Alignment.Center){Text("添加第一个动作开始记录")}}
            exercises.forEach{we->
                val expanded=expandedActions[we.id]?:true
                val header=@Composable {
                    ExerciseGroupHeader(we,repo,settings,expanded,{expandedActions[we.id]=it},{onAddBefore(we)},{scope.launch(Dispatchers.IO){repo.deleteWorkoutExercise(we)}})
                }
                if(expanded)stickyHeader(key="exercise-header-${we.id}"){header()}else item(key="exercise-header-${we.id}"){header()}
                if(expanded)item(key="exercise-content-${we.id}"){
                    ExerciseGroupContent(we,repo,settings){deleted->scope.launch{val action=snack.showSnackbar("已删除第 ${deleted.setIndex} 组","撤销",duration=SnackbarDuration.Short);if(action==SnackbarResult.ActionPerformed)withContext(Dispatchers.IO){repo.restoreSet(deleted)};snack.currentSnackbarData?.dismiss()}}
                }
            }
        }
    }
    if(editWorkout)WorkoutInfoDialog(workout,repo.dao,onClose={editWorkout=false}){updated->scope.launch{withContext(Dispatchers.IO){repo.dao.updateWorkout(updated)};onWorkoutUpdated(updated);editWorkout=false}}
}

@Composable private fun ExerciseGroupHeader(we:WorkoutExerciseEntity,repo:FitLogRepository,settings:UserSettings,expanded:Boolean,onExpandedChange:(Boolean)->Unit,onInsertBefore:()->Unit,onRemove:()->Unit){
    val sets by repo.dao.sets(we.id).collectAsStateWithLifecycle(emptyList());var last by remember{mutableStateOf<LastExerciseSession?>(null)};var best by remember{mutableStateOf<ExerciseHistoryBest?>(null)};var exercise by remember{mutableStateOf<ExerciseEntity?>(null)};var menu by remember{mutableStateOf(false)};var confirmRemove by remember{mutableStateOf(false)};val weightUnit=settings.weightUnit
    LaunchedEffect(we.exerciseId){we.exerciseId?.let{id->withContext(Dispatchers.IO){exercise=repo.dao.exercise(id);last=repo.dao.lastExerciseSession(id);best=repo.dao.exerciseHistoryBest(id)}}}
    fun shown(value:Double?)=value?.let{UnitConversions.oneDecimal(UnitConversions.weightFromKg(it,weightUnit))}
    Surface(color=MaterialTheme.colorScheme.background){
        Card(Modifier.fillMaxWidth().padding(start=12.dp,end=12.dp,top=6.dp,bottom=if(expanded)2.dp else 6.dp)){Column(Modifier.padding(12.dp)){Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f).clickable{onExpandedChange(!expanded)}){Text(we.exerciseNameSnapshot,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis);Text(if(expanded)we.muscleSnapshot else "${we.muscleSnapshot} · ${sets.count{it.completed}}/${sets.size} 组已完成",style=MaterialTheme.typography.bodySmall);if(expanded)last?.let{if(exercise?.bodyweight==true){Text("上次 ${LocalDate.ofEpochDay(it.dateEpochDay)} · ${it.setCount}组/${it.totalReps}次",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)}else{Text("上次 ${LocalDate.ofEpochDay(it.dateEpochDay)} · ${it.setCount}组/${it.totalReps}次 · 末组 ${shown(it.lastWeightKg)?:"—"}$weightUnit",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary);Text("上次最佳 1RM ${shown(it.bestOneRm)?:"—"}$weightUnit · 历史最高 ${shown(best?.maxWeightKg)?:"—"}$weightUnit / 1RM ${shown(best?.maxOneRm)?:"—"}$weightUnit",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)}}};IconButton({onExpandedChange(!expanded)}){Icon(if(expanded)Icons.Default.ExpandLess else Icons.Default.ExpandMore,if(expanded)"折叠动作" else "展开动作")};Box{IconButton({menu=true}){Icon(Icons.Default.MoreVert,"动作操作")};DropdownMenu(menu,{menu=false}){DropdownMenuItem({Text("在此前添加动作")},{menu=false;onInsertBefore()},leadingIcon={Icon(Icons.AutoMirrored.Filled.PlaylistAdd,null)});DropdownMenuItem({Text("删除动作")},{menu=false;confirmRemove=true},leadingIcon={Icon(Icons.Default.Delete,null)})}}}
        }
    }}
    if(confirmRemove)AlertDialog(onDismissRequest={confirmRemove=false},title={Text("删除动作？")},text={Text("将删除“${we.exerciseNameSnapshot}”及其 ${sets.size} 组记录。此操作无法撤销。")},confirmButton={TextButton({confirmRemove=false;onRemove()}){Text("删除",color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton({confirmRemove=false}){Text("取消")}})
}

@Composable private fun ExerciseGroupContent(we:WorkoutExerciseEntity,repo:FitLogRepository,settings:UserSettings,onDeleted:(TrainingSetEntity)->Unit){
    val sets by repo.dao.sets(we.id).collectAsStateWithLifecycle(emptyList())
    val latestBody by repo.dao.latestBody().collectAsStateWithLifecycle(null)
    val scope=rememberCoroutineScope()
    var exercise by remember{mutableStateOf<ExerciseEntity?>(null)}
    LaunchedEffect(we.exerciseId){exercise=we.exerciseId?.let{withContext(Dispatchers.IO){repo.dao.exercise(it)}}}
    Card(Modifier.fillMaxWidth().padding(start=12.dp,end=12.dp,top=2.dp,bottom=6.dp)){
        Column(Modifier.padding(12.dp)){
            sets.filter{settings.showWarmup||it.setType!="热身组"}.forEach{s->key(s.id){TrainingSetRow(s,repo,settings.weightUnit,exercise,latestBody?.weightKg,we.orderIndex==0&&s.setIndex==1,onDeleted)}}
            FilledTonalButton({scope.launch(Dispatchers.IO){repo.addSet(we.id,settings.restSeconds)}},Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null);Text(if(sets.isEmpty())"添加一组" else "复制上一组")}
        }
    }
}

@Composable private fun TrainingSetRow(set:TrainingSetEntity,repo:FitLogRepository,weightUnit:String,exercise:ExerciseEntity?,latestBodyKg:Double?,firstWorkoutSet:Boolean,onDeleted:(TrainingSetEntity)->Unit){
    val scope=rememberCoroutineScope();val rounds by repo.dao.setRounds(set.id).collectAsStateWithLifecycle(emptyList());var weight by remember(set.id,set.weightKg,weightUnit){mutableStateOf(set.weightKg?.let{UnitConversions.oneDecimal(UnitConversions.weightFromKg(it,weightUnit)).toString()}?:"")};var reps by remember(set.id,set.reps){mutableStateOf(set.reps?.toString()?:"")};var details by remember{mutableStateOf(false)};var typeMenu by remember{mutableStateOf(false)};var confirmDelete by remember{mutableStateOf(false)}
    val multi=set.setType in listOf("递增组","递减组")
    val weightStep=UnitConversions.weightFromKg(2.5,weightUnit)
    fun save(w:String=weight,r:String=reps,type:String=set.setType,start:Boolean=false){scope.launch(Dispatchers.IO){if(start)repo.markSetStarted(set.id);val stored=w.toDoubleOrNull()?.let{UnitConversions.weightToKg(it,weightUnit)};repo.updateSet(set.copy(weightKg=stored,extraLoadKg=if(exercise?.weightedExercise==true)stored else set.extraLoadKg,reps=r.toIntOrNull(),rir=null,rpe=null,setType=type));if(type in listOf("递增组","递减组")&&repo.dao.setRoundsOnce(set.id).isEmpty())repo.addSetRound(set.id)}}
    fun remove(){scope.launch(Dispatchers.IO){repo.deleteSet(set.id)?.let{withContext(Dispatchers.Main){onDeleted(it)}}}}
    val dismiss=rememberSwipeToDismissBoxState(confirmValueChange={value->if(value==SwipeToDismissBoxValue.EndToStart)confirmDelete=true;false})
    SwipeToDismissBox(state=dismiss,enableDismissFromStartToEnd=false,backgroundContent={Box(Modifier.fillMaxSize().padding(12.dp),contentAlignment=Alignment.CenterEnd){Icon(Icons.Default.Delete,"滑动删除组",tint=MaterialTheme.colorScheme.error)}},content={
        Surface(tonalElevation=1.dp,shape=MaterialTheme.shapes.medium,modifier=Modifier.fillMaxWidth().padding(vertical=4.dp)){
            Column(Modifier.fillMaxWidth().padding(8.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Text("${set.setIndex}",Modifier.width(20.dp))
                    Box{AssistChip({typeMenu=true},{Text(set.setType.removeSuffix("组"))});DropdownMenu(typeMenu,{typeMenu=false}){listOf("热身组","正式组","递增组","递减组","顶组","补量组","失败组","测试组").forEach{type->DropdownMenuItem({Text(type)},{save(type=type);typeMenu=false})}}}
                    Text(if(multi)"${rounds.size} 轮" else if(exercise?.bodyweight==true)"次数" else "重量与次数",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                    IconButton({scope.launch(Dispatchers.IO){repo.addSet(set.workoutExerciseId,set.restSeconds,set.setIndex)}},Modifier.size(36.dp)){Icon(Icons.AutoMirrored.Filled.PlaylistAdd,"在第 ${set.setIndex} 组前添加一组")}
                    Checkbox(set.completed,{scope.launch(Dispatchers.IO){repo.markSetCompleted(set.id,it)}})
                }
                if(!multi)Row(Modifier.fillMaxWidth().padding(start=26.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    if(exercise?.bodyweight!=true){
                    OutlinedTextField(weight,{v->weight=v.filter{it.isDigit()||it=='.'};save(w=weight,start=true)},label={Text(if(exercise?.weightedExercise==true)"额外负重 $weightUnit" else "重量 $weightUnit")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.weight(1.2f).testTag("set-weight"))
                    VerticalStepper({val v=((weight.toDoubleOrNull()?:0.0)+weightStep).coerceAtLeast(0.0);weight=UnitConversions.oneDecimal(v).toString();save(w=weight,start=true)},{val v=((weight.toDoubleOrNull()?:0.0)-weightStep).coerceAtLeast(0.0);weight=UnitConversions.oneDecimal(v).toString();save(w=weight,start=true)},"重量")
                    }
                    OutlinedTextField(reps,{v->reps=v.filter{it.isDigit()};save(r=reps,start=true)},label={Text("次数")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.weight(1f).testTag("set-reps"))
                    VerticalStepper({reps=((reps.toIntOrNull()?:0)+1).toString();save(r=reps,start=true)},{reps=((reps.toIntOrNull()?:0)-1).coerceAtLeast(0).toString();save(r=reps,start=true)},"次数")
                }
                if(multi)RoundEditor(set,rounds,repo,weightUnit,exercise?.bodyweight==true)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    val flags=buildList{
                        add(if(firstWorkoutSet)"首组不计休息" else "休息 ${set.restSeconds} 秒")
                        if(exercise?.perSideWeight==true)add("每侧")
                        if(set.belt)add("腰带")
                        if(set.protectiveGear)add("护具")
                        if(exercise?.weightedExercise==true)add("负重动作")
                        if(exercise?.bodyweight==true)add("自重动作")
                    }
                    Text(flags.joinToString(" · "),style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(start=26.dp).weight(1f),maxLines=2)
                    IconButton({details=true}){Icon(Icons.Default.Tune,"组详情")}
                }
            }
        }
    })
    if(details)SetDetailsDialog(set,weightUnit,exercise,latestBodyKg,onClose={details=false}){updated->scope.launch(Dispatchers.IO){repo.updateSet(updated.copy(rir=null,rpe=null));withContext(Dispatchers.Main){details=false}}}
    if(confirmDelete)AlertDialog(onDismissRequest={confirmDelete=false},title={Text("删除第 ${set.setIndex} 组？")},text={Text("删除后可在底部提示中撤销。")},confirmButton={TextButton({confirmDelete=false;remove()}){Text("删除",color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton({confirmDelete=false}){Text("取消")}})
}

@Composable private fun VerticalStepper(onPlus:()->Unit,onMinus:()->Unit,label:String){
    Column(Modifier.width(34.dp),horizontalAlignment=Alignment.CenterHorizontally){
        IconButton(onPlus,Modifier.size(34.dp)){Icon(Icons.Default.Add,"增加$label")}
        IconButton(onMinus,Modifier.size(34.dp)){Icon(Icons.Default.Remove,"减少$label")}
    }
}

@Composable private fun RoundEditor(set:TrainingSetEntity,rounds:List<TrainingSetRoundEntity>,repo:FitLogRepository,weightUnit:String,bodyweight:Boolean){
    val scope=rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(start=26.dp,top=4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        rounds.forEach{round->
            var weight by remember(round.id,round.weightKg,weightUnit){mutableStateOf(round.weightKg?.let{UnitConversions.oneDecimal(UnitConversions.weightFromKg(it,weightUnit)).toString()}?:"")}
            var reps by remember(round.id,round.reps){mutableStateOf(round.reps?.toString()?:"")}
            val step=UnitConversions.weightFromKg(2.5,weightUnit)
            fun save(){scope.launch(Dispatchers.IO){repo.markSetStarted(set.id);repo.updateSetRound(round.copy(weightKg=weight.toDoubleOrNull()?.let{UnitConversions.weightToKg(it,weightUnit)},reps=reps.toIntOrNull()))}}
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("第 ${round.roundIndex} 轮",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                if(rounds.size>1)IconButton({scope.launch(Dispatchers.IO){repo.deleteSetRound(round)}}){Icon(Icons.Default.Close,"删除轮次")}
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                if(!bodyweight){OutlinedTextField(weight,{weight=it.filter{c->c.isDigit()||c=='.'};save()},label={Text(if(round.roundIndex==1&&set.setType=="递增组")"起始重量" else "重量")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.weight(1f));VerticalStepper({weight=UnitConversions.oneDecimal((weight.toDoubleOrNull()?:0.0)+step).toString();save()},{weight=UnitConversions.oneDecimal(((weight.toDoubleOrNull()?:0.0)-step).coerceAtLeast(0.0)).toString();save()},"轮次重量")}
                OutlinedTextField(reps,{reps=it.filter(Char::isDigit);save()},label={Text("次数")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.weight(.8f))
                VerticalStepper({reps=((reps.toIntOrNull()?:0)+1).toString();save()},{reps=((reps.toIntOrNull()?:0)-1).coerceAtLeast(0).toString();save()},"轮次次数")
            }
        }
        TextButton({scope.launch(Dispatchers.IO){repo.addSetRound(set.id)}}){Icon(Icons.Default.Add,null);Text("增加一轮")}
    }
}

@Composable private fun SetDetailsDialog(initial:TrainingSetEntity,weightUnit:String,exercise:ExerciseEntity?,latestBodyKg:Double?,onClose:()->Unit,onSave:(TrainingSetEntity)->Unit){
    fun shown(value:Double?)=value?.let{UnitConversions.oneDecimal(UnitConversions.weightFromKg(it,weightUnit)).toString()}?:""
    var type by remember{mutableStateOf(initial.setType)};var left by remember{mutableStateOf(initial.leftReps?.toString()?:"")};var right by remember{mutableStateOf(initial.rightReps?.toString()?:"")};var rest by remember{mutableStateOf(initial.restSeconds.toString())};var notes by remember{mutableStateOf(initial.notes)};var separate by remember{mutableStateOf(initial.separateSides)};var belt by remember{mutableStateOf(initial.belt)};var gear by remember{mutableStateOf(initial.protectiveGear)};val bodySnapshot=initial.bodyweightSnapshotKg?:latestBodyKg
    AlertDialog(onDismissRequest=onClose,title={Text("第 ${initial.setIndex} 组详情")},text={LazyColumn{item{Text("组类型");Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("热身组","正式组","递增组","递减组","顶组","补量组","失败组","测试组").forEach{v->FilterChip(type==v,{type=v},{Text(v)})}};Text("重量与次数请在动作记录页直接修改",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=6.dp));OutlinedTextField(rest,{rest=it.filter(Char::isDigit)},label={Text("休息秒数（完成时自动计算，可手动修改）")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth());if(exercise?.perSideWeight==true)Text("本动作按每侧重量记录",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(top=6.dp));ToggleRow("左右分开记录",separate){separate=it};if(separate)Row{OutlinedTextField(left,{left=it.filter(Char::isDigit)},label={Text("左侧次数")},modifier=Modifier.weight(1f));OutlinedTextField(right,{right=it.filter(Char::isDigit)},label={Text("右侧次数")},modifier=Modifier.weight(1f))};if(exercise?.weightedExercise==true){Text("负重动作 · 最近空腹体重：${shown(bodySnapshot).ifBlank{"暂无记录"}}${if(bodySnapshot==null)"" else weightUnit}",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=8.dp))};ToggleRow("使用腰带",belt){belt=it};ToggleRow("使用护具",gear){gear=it};OutlinedTextField(notes,{notes=it},label={Text("备注")},modifier=Modifier.fillMaxWidth())}}},confirmButton={TextButton({onSave(initial.copy(setType=type,rir=null,rpe=null,leftReps=if(separate)left.toIntOrNull()else null,rightReps=if(separate)right.toIntOrNull()else null,restSeconds=rest.toIntOrNull()?.coerceIn(0,3600)?:90,bodyweightSnapshotKg=if(exercise?.weightedExercise==true)bodySnapshot else null,assistanceKg=null,perSideWeight=exercise?.perSideWeight?:false,separateSides=separate,belt=belt,protectiveGear=gear,notes=notes))}){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
}

@Composable private fun ToggleRow(label:String,value:Boolean,onChange:(Boolean)->Unit){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(value,onChange)}}

@Composable private fun WorkoutInfoDialog(initial:WorkoutEntity?,dao:FitLogDao,onClose:()->Unit,onSave:(WorkoutEntity)->Unit){
    val base=initial?:WorkoutEntity(dateEpochDay=LocalDate.now().toEpochDay(),startedAt=System.currentTimeMillis())
    val options by dao.lookupOptions(LookupTypes.TRAINING_PART).collectAsStateWithLifecycle(emptyList());var date by remember{mutableStateOf(LocalDate.ofEpochDay(base.dateEpochDay).toString())};var selected by remember(base.id){mutableStateOf(base.bodyParts.split('、','＋',',').map{it.trim()}.filter{it.isNotBlank()}.toSet())};var notes by remember{mutableStateOf(base.notes)};var manage by remember{mutableStateOf(false)}
    val parsed=runCatching{LocalDate.parse(date).toEpochDay()}.getOrNull()
    AlertDialog(onDismissRequest=onClose,title={Text(if(initial==null)"开始空白训练" else "编辑训练资料")},text={LazyColumn{item{OutlinedTextField(date,{date=it},label={Text("日期 YYYY-MM-DD*")},singleLine=true,modifier=Modifier.fillMaxWidth());Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("训练部位（可多选）",Modifier.weight(1f));IconButton({manage=true}){Icon(Icons.Default.Settings,"管理训练部位")}};Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){options.forEach{option->FilterChip(option.name in selected,{selected=if(option.name in selected)selected-option.name else selected+option.name},{Text(option.name)},modifier=Modifier.testTag("workout-part-${option.name}"))}};Text("训练名称：${selected.joinToString("＋").ifBlank{"请选择训练部位"}}",style=MaterialTheme.typography.bodyMedium,modifier=Modifier.padding(vertical=8.dp));OutlinedTextField(notes,{notes=it},label={Text("备注")},minLines=2,modifier=Modifier.fillMaxWidth())}}},confirmButton={TextButton({parsed?.let{day->val ordered=options.map{it.name}.filter{it in selected};onSave(base.copy(dateEpochDay=day,name=ordered.joinToString("＋"),bodyParts=ordered.joinToString("、"),notes=notes.trim(),readiness=null))}},enabled=parsed!=null&&selected.isNotEmpty()){Text(if(initial==null)"开始" else "保存")}},dismissButton={TextButton(onClose){Text("取消")}})
    if(manage)LookupOptionsDialog(dao,LookupTypes.TRAINING_PART,"训练部位"){manage=false}
}

@Composable private fun WorkoutDetailDialog(workout:WorkoutEntity,dao:FitLogDao,onClose:()->Unit,onSaveTemplate:()->Unit,onModify:()->Unit){
    var exercises by remember{mutableStateOf<List<WorkoutExerciseEntity>>(emptyList())};var sets by remember{mutableStateOf<Map<Long,List<TrainingSetEntity>>>(emptyMap())}
    LaunchedEffect(workout.id){withContext(Dispatchers.IO){val rows=dao.workoutExercisesOnce(workout.id);exercises=rows;sets=rows.associate{it.id to dao.setsOnce(it.id)}}}
    AlertDialog(onDismissRequest=onClose,title={Text(workout.name)},text={LazyColumn(Modifier.heightIn(max=520.dp)){item{val formal=TrainingCalculations.formalDurationSeconds(workout,sets.values.flatten());Text("${LocalDate.ofEpochDay(workout.dateEpochDay)} · 总时长 ${workout.durationSeconds/60} 分钟 · 正式 ${formal?.div(60)?.let{"$it 分钟"}?:"暂无"}");if(workout.notes.isNotBlank())Text(workout.notes,Modifier.padding(top=4.dp));HorizontalDivider(Modifier.padding(vertical=8.dp))};if(exercises.isEmpty())item{Text("本次训练没有动作记录")}else items(exercises,key={it.id}){exercise->Column(Modifier.fillMaxWidth().padding(vertical=8.dp)){val repsOnly=exercise.recordTypeSnapshot=="自重×次数";Text(exercise.exerciseNameSnapshot,style=MaterialTheme.typography.titleMedium);sets[exercise.id].orEmpty().forEach{set->val performance=if(repsOnly)"${set.reps?:"—"} 次" else "${set.weightKg?:"—"} kg × ${set.reps?:"—"}";Text("第${set.setIndex}组 · ${set.setType} · $performance · 休息 ${set.restSeconds}秒${if(set.completed)" · 已完成" else ""}",style=MaterialTheme.typography.bodyMedium)}}}}},confirmButton={TextButton(onClose){Text("关闭")}},dismissButton={Row{TextButton(onSaveTemplate){Icon(Icons.Default.BookmarkAdd,null);Text("保存为模板")};TextButton(onModify){Icon(Icons.Default.Edit,null);Text("修改")}}})
}

@Composable private fun LookupOptionsDialog(dao:FitLogDao,type:String,title:String,onClose:()->Unit){
    val scope=rememberCoroutineScope();var rows by remember{mutableStateOf<List<LookupOptionEntity>>(emptyList())};var refresh by remember{mutableIntStateOf(0)};var editing by remember{mutableStateOf<LookupOptionEntity?>(null)};var error by remember{mutableStateOf("")}
    LaunchedEffect(type,refresh){rows=withContext(Dispatchers.IO){dao.lookupOptionsOnce(type)}}
    fun change(block:suspend ()->Unit){scope.launch{runCatching{withContext(Dispatchers.IO){block()}}.onFailure{error=it.message?:"保存失败"};refresh++}}
    AlertDialog(onDismissRequest=onClose,title={Text("管理$title")},text={Column{Button({editing=LookupOptionEntity(type=type,name="",orderIndex=(rows.maxOfOrNull{it.orderIndex}?:-1)+1)},Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null);Text("新增$title")};if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error);LazyColumn(Modifier.heightIn(max=400.dp)){items(rows,key={it.id}){option->ListItem(headlineContent={Text(option.name)},supportingContent={Text(if(option.deleted)"已隐藏" else "使用中")},modifier=Modifier.clickable{editing=option},trailingContent={IconButton({change{dao.updateLookupOption(option.copy(deleted=!option.deleted))}}){Icon(if(option.deleted)Icons.Default.Restore else Icons.Default.VisibilityOff,if(option.deleted)"恢复" else "隐藏")}})}}}},confirmButton={TextButton(onClose){Text("完成")}})
    editing?.let{option->var name by remember(option.id){mutableStateOf(option.name)};AlertDialog(onDismissRequest={editing=null},title={Text(if(option.id==0L)"新增$title" else "修改$title")},text={OutlinedTextField(name,{name=it},label={Text("名称*")},singleLine=true)},confirmButton={TextButton({if(name.isNotBlank()){change{if(option.id==0L)dao.insertLookupOption(option.copy(name=name.trim()))else dao.updateLookupOption(option.copy(name=name.trim()))};editing=null}},enabled=name.isNotBlank()){Text("保存")}},dismissButton={TextButton({editing=null}){Text("取消")}})}
}

@Composable private fun ExercisePicker(repo:FitLogRepository,onClose:()->Unit,onPick:(ExerciseEntity)->Unit){
    var q by remember{mutableStateOf("")};var rows by remember{mutableStateOf<List<ExerciseEntity>>(emptyList())};var detail by remember{mutableStateOf<ExerciseEntity?>(null)};var action by remember{mutableStateOf<ExerciseEntity?>(null)};var edit by remember{mutableStateOf<ExerciseEntity?>(null)};var refresh by remember{mutableIntStateOf(0)};val scope=rememberCoroutineScope()
    LaunchedEffect(q,refresh){rows=withContext(Dispatchers.IO){repo.dao.searchExercises(q,50)}}
    AlertDialog(onDismissRequest=onClose,title={Text("选择动作")},confirmButton={},dismissButton={TextButton(onClose){Text("关闭")}},text={Column{
        Row(verticalAlignment=Alignment.CenterVertically){Text("点击添加，长按可修改或复制新增",style=MaterialTheme.typography.bodySmall,modifier=Modifier.weight(1f));TextButton({edit=ExerciseEntity(id="",name="",primaryMuscle="胸",equipment="哑铃",movementPattern="自定义",builtIn=false,userCreated=true)}){Text("新增")}}
        OutlinedTextField(q,{q=it},label={Text("名称、别名或拼音")},leadingIcon={Icon(Icons.Default.Search,null)},modifier=Modifier.testTag("exercise-search"))
        LazyColumn(Modifier.heightIn(max=520.dp)){items(rows,key={it.id}){e->ListItem(headlineContent={Text(e.name,maxLines=2,overflow=TextOverflow.Ellipsis)},supportingContent={Text("${e.primaryMuscle} · ${e.equipment} · ${e.recordType}",maxLines=1,overflow=TextOverflow.Ellipsis)},modifier=Modifier.testTag("exercise-${e.id}").combinedClickable(onClick={onPick(e)},onLongClick={action=e}),trailingContent={Row{if(e.favorite)Icon(Icons.Default.Star,null);IconButton({detail=e}){Icon(Icons.Default.Info,"查看动作详情")}}})}}
    }})
    detail?.let{ExerciseDetailsDialog(it){detail=null}}
    action?.let{e->AlertDialog(onDismissRequest={action=null},title={Text(e.name,maxLines=2)},text={Text("修改内置动作时会另存为自定义动作，不影响原始数据。")},confirmButton={TextButton({edit=if(e.builtIn)e.copy(id="",name="${e.name}（自定义）",builtIn=false,userCreated=true)else e;action=null}){Text("修改")}},dismissButton={Row{TextButton({scope.launch{val copied=withContext(Dispatchers.IO){repo.copyExercise(e.id)};q=copied?.name.orEmpty();refresh++};action=null}){Text("复制新增")};TextButton({action=null}){Text("取消")}}})}
    edit?.let{draft->ExerciseEditor(draft,repo.dao,onClose={edit=null}){saved->scope.launch{withContext(Dispatchers.IO){repo.saveCustomExercise(saved)};q=saved.name;refresh++};edit=null}}
}

@Composable private fun ExerciseManager(repo:FitLogRepository,onClose:()->Unit){
    var q by remember{mutableStateOf("")}
    var rows by remember{mutableStateOf<List<ExerciseEntity>>(emptyList())}
    val deleted by repo.dao.deletedExercises().collectAsStateWithLifecycle(emptyList())
    var showDeleted by remember{mutableStateOf(false)}
    var edit by remember{mutableStateOf<ExerciseEntity?>(null)}
    var detail by remember{mutableStateOf<ExerciseEntity?>(null)}
    var menuId by remember{mutableStateOf<String?>(null)}
    var refresh by remember{mutableIntStateOf(0)}
    val scope=rememberCoroutineScope()
    fun change(block:suspend ()->Unit){scope.launch(Dispatchers.IO){block();withContext(Dispatchers.Main){refresh++}}}
    LaunchedEffect(q,showDeleted,refresh){if(!showDeleted)rows=withContext(Dispatchers.IO){repo.dao.searchExercises(q,100)}}
    AlertDialog(
        onDismissRequest=onClose,
        title={Text("${if(showDeleted)"已删除动作" else "动作库"}（${if(showDeleted)deleted.size else rows.size}）")},
        confirmButton={TextButton(onClose){Text("完成")}},
        text={Column{
            Row{FilterChip(showDeleted,{showDeleted=!showDeleted},{Text("已删除")});Spacer(Modifier.weight(1f));Button({edit=ExerciseEntity(id="",name="",primaryMuscle="胸",equipment="哑铃",movementPattern="自定义",builtIn=false,userCreated=true)}){Text("新增")}}
            if(!showDeleted)OutlinedTextField(q,{q=it},label={Text("搜索")},modifier=Modifier.fillMaxWidth())
            LazyColumn(Modifier.heightIn(max=560.dp)){
                items(if(showDeleted)deleted else rows,key={it.id}){e->
                    ListItem(
                        headlineContent={Text(e.name,maxLines=2,overflow=TextOverflow.Ellipsis)},
                        supportingContent={Text("${e.primaryMuscle} · ${e.equipment}",maxLines=1,overflow=TextOverflow.Ellipsis)},
                        modifier=Modifier.clickable{detail=e},
                        trailingContent={
                            if(showDeleted)IconButton({change{repo.dao.setExerciseDeleted(e.id,false)}}){Icon(Icons.Default.Restore,"恢复")}
                            else Box{
                                IconButton({menuId=e.id}){Icon(Icons.Default.MoreVert,"动作菜单")}
                                DropdownMenu(menuId==e.id,{menuId=null}){
                                    DropdownMenuItem({Text(if(e.favorite)"取消收藏" else "收藏")},{change{repo.dao.updateExercise(e.copy(favorite=!e.favorite))};menuId=null},leadingIcon={Icon(if(e.favorite)Icons.Default.Star else Icons.Default.StarBorder,null)})
                                    DropdownMenuItem({Text("复制")},{change{repo.copyExercise(e.id)};menuId=null},leadingIcon={Icon(Icons.Default.ContentCopy,null)})
                                    if(e.userCreated)DropdownMenuItem({Text("编辑")},{edit=e;menuId=null},leadingIcon={Icon(Icons.Default.Edit,null)})
                                    DropdownMenuItem({Text("删除")},{change{repo.deleteExercise(e.id)};menuId=null},leadingIcon={Icon(Icons.Default.Delete,null)})
                                }
                            }
                        }
                    )
                }
            }
        }}
    )
    edit?.let{ExerciseEditor(it,repo.dao,onClose={edit=null}){saved->q=saved.name;change{repo.saveCustomExercise(saved)};edit=null}}
    detail?.let{ExerciseDetailsDialog(it){detail=null}}
}

@Composable private fun ExerciseEditor(initial:ExerciseEntity,dao:FitLogDao,onClose:()->Unit,onSave:(ExerciseEntity)->Unit){
    val equipmentOptions by dao.lookupOptions(LookupTypes.EQUIPMENT).collectAsStateWithLifecycle(emptyList());var manageEquipment by remember{mutableStateOf(false)};var name by remember{mutableStateOf(initial.name)};var aliases by remember{mutableStateOf(initial.aliases)};var muscle by remember{mutableStateOf(initial.primaryMuscle)};var equipment by remember{mutableStateOf(initial.equipment)};var recordType by remember{mutableStateOf(initial.recordType)};var weightUnit by remember{mutableStateOf(initial.weightUnit)};var compound by remember{mutableStateOf(initial.compound)};var unilateral by remember{mutableStateOf(initial.unilateral)};var perSide by remember{mutableStateOf(initial.perSideWeight)};var bodyweight by remember{mutableStateOf(initial.bodyweight)};var weighted by remember{mutableStateOf(initial.weightedExercise)};var instructions by remember{mutableStateOf(initial.instructions)};var technique by remember{mutableStateOf(initial.techniqueTips)};var mistakes by remember{mutableStateOf(initial.commonMistakes)};var safety by remember{mutableStateOf(initial.safetyTips)}
    AlertDialog(onDismissRequest=onClose,title={Text(if(initial.id.isBlank())"新增动作" else "编辑动作")},text={LazyColumn{item{OutlinedTextField(name,{name=it},label={Text("名称*")},modifier=Modifier.fillMaxWidth());OutlinedTextField(aliases,{aliases=it},label={Text("中文别名（逗号分隔）")},modifier=Modifier.fillMaxWidth());OutlinedTextField(muscle,{muscle=it},label={Text("主要肌群*")},modifier=Modifier.fillMaxWidth());Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("器械*",Modifier.weight(1f));IconButton({manageEquipment=true}){Icon(Icons.Default.Settings,"管理器械")}};Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){(equipmentOptions.map{it.name}+listOf(equipment).filter{current->equipmentOptions.none{it.name==current}}).filter{it.isNotBlank()}.distinct().forEach{value->FilterChip(equipment==value,{equipment=value},{Text(value)})}};Text("默认记录类型",Modifier.padding(top=8.dp));Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("重量×次数","单边重量×次数","自重×次数","自重加负重×次数","辅助重量×次数","时间","距离","配速","心率").forEach{v->FilterChip(recordType==v,{recordType=v},{Text(v)})}};Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("kg","lb").forEach{v->FilterChip(weightUnit==v,{weightUnit=v},{Text("默认 $v")})}};ToggleRow("复合动作",compound){compound=it};ToggleRow("单侧动作",unilateral){unilateral=it};ToggleRow("重量按每侧记录",perSide){perSide=it};ToggleRow("自重动作",bodyweight){checked->bodyweight=checked;if(checked){weighted=false;perSide=false;recordType="自重×次数"}};if(bodyweight)Text("自重动作仅记录次数，不显示重量输入。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary);ToggleRow("是否属于负重动作",weighted){checked->weighted=checked;if(checked){bodyweight=false;recordType="重量×次数"}};OutlinedTextField(instructions,{instructions=it},label={Text("动作说明")},minLines=2,modifier=Modifier.fillMaxWidth());OutlinedTextField(technique,{technique=it},label={Text("技术提示")},minLines=2,modifier=Modifier.fillMaxWidth());OutlinedTextField(mistakes,{mistakes=it},label={Text("常见错误")},minLines=2,modifier=Modifier.fillMaxWidth());OutlinedTextField(safety,{safety=it},label={Text("安全提示")},minLines=2,modifier=Modifier.fillMaxWidth())}}},confirmButton={TextButton({if(name.isNotBlank()&&muscle.isNotBlank()&&equipment.isNotBlank())onSave(initial.copy(name=name.trim(),aliases=aliases.trim(),primaryMuscle=muscle.trim(),equipment=equipment,compound=compound,unilateral=unilateral,perSideWeight=if(bodyweight)false else perSide,bodyweight=bodyweight,weightedExercise=if(bodyweight)false else weighted,extraLoadAllowed=!bodyweight&&weighted,recordType=if(bodyweight)"自重×次数" else recordType,weightUnit=weightUnit,instructions=instructions.trim(),techniqueTips=technique.trim(),commonMistakes=mistakes.trim(),safetyTips=safety.trim(),sourceType="用户录入"))},enabled=name.isNotBlank()&&muscle.isNotBlank()&&equipment.isNotBlank()){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
    if(manageEquipment)LookupOptionsDialog(dao,LookupTypes.EQUIPMENT,"器械"){manageEquipment=false}
}

@Composable private fun ExerciseDetailsDialog(exercise:ExerciseEntity,onClose:()->Unit){
    @Composable fun section(title:String,value:String){if(value.isNotBlank()){Text(title,style=MaterialTheme.typography.titleSmall,modifier=Modifier.padding(top=10.dp));Text(value)}}
    AlertDialog(onDismissRequest=onClose,title={Text(exercise.name)},text={LazyColumn{item{Text("${exercise.primaryMuscle} · ${exercise.equipment}",color=MaterialTheme.colorScheme.primary);if(exercise.aliases.isNotBlank())Text("别名：${exercise.aliases}");Text("记录：${exercise.recordType} · ${exercise.weightUnit}");Text(listOfNotNull("复合".takeIf{exercise.compound},"单侧".takeIf{exercise.unilateral},"每侧重量".takeIf{exercise.perSideWeight},"自重".takeIf{exercise.bodyweight},"负重动作".takeIf{exercise.weightedExercise}).joinToString(" · ").ifBlank{"常规动作"});section("动作说明",exercise.instructions);section("技术提示",exercise.techniqueTips);section("常见错误",exercise.commonMistakes);section("安全提示",exercise.safetyTips);Text("来源：${exercise.sourceType}",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=12.dp))}}},confirmButton={TextButton(onClose){Text("关闭")}})
}

@Composable private fun TemplateManager(repo:FitLogRepository,onClose:()->Unit,onApply:(Long)->Unit){
    val templates by repo.dao.trainingTemplates().collectAsStateWithLifecycle(emptyList());val scope=rememberCoroutineScope();var edit by remember{mutableStateOf<TrainingTemplateEntity?>(null)}
    AlertDialog(onDismissRequest=onClose,title={Text("训练模板")},confirmButton={TextButton(onClose){Text("关闭")}},text={if(templates.isEmpty())Box(Modifier.height(120.dp),contentAlignment=Alignment.Center){Text("暂无训练模板")}else LazyColumn(Modifier.heightIn(max=480.dp)){items(templates,key={it.id}){t->ListItem(headlineContent={Text(t.name)},supportingContent={Text(t.bodyParts)},modifier=Modifier.clickable{onApply(t.id)},trailingContent={Row{IconButton({edit=t}){Icon(Icons.Default.Edit,"编辑")};IconButton({scope.launch(Dispatchers.IO){repo.duplicateTrainingTemplate(t.id)}}){Icon(Icons.Default.ContentCopy,"复制")};IconButton({scope.launch(Dispatchers.IO){repo.dao.deleteTrainingTemplate(t)}}){Icon(Icons.Default.Delete,"删除")}}})}}})
    edit?.let{TemplateContentEditor(it,repo){edit=null}}
}

@Composable private fun TemplateContentEditor(initial:TrainingTemplateEntity,repo:FitLogRepository,onClose:()->Unit){
    val scope=rememberCoroutineScope();var name by remember(initial.id){mutableStateOf(initial.name)};var parts by remember(initial.id){mutableStateOf(initial.bodyParts)};var notes by remember(initial.id){mutableStateOf(initial.notes)};var rows by remember{mutableStateOf<List<TrainingTemplateExerciseEntity>>(emptyList())};var refresh by remember{mutableIntStateOf(0)};var editItem by remember{mutableStateOf<TrainingTemplateExerciseEntity?>(null)};var add by remember{mutableStateOf(false)}
    fun change(block:suspend ()->Unit){scope.launch{withContext(Dispatchers.IO){block()};refresh++}}
    LaunchedEffect(initial.id,refresh){rows=withContext(Dispatchers.IO){repo.dao.trainingTemplateExercises(initial.id)}}
    AlertDialog(onDismissRequest=onClose,title={Text("编辑训练模板")},text={LazyColumn(Modifier.heightIn(max=520.dp)){item{OutlinedTextField(name,{name=it},label={Text("模板名称*")},modifier=Modifier.fillMaxWidth());OutlinedTextField(parts,{parts=it},label={Text("训练部位")},modifier=Modifier.fillMaxWidth());OutlinedTextField(notes,{notes=it},label={Text("备注")},modifier=Modifier.fillMaxWidth());Button({add=true},Modifier.fillMaxWidth().padding(vertical=8.dp)){Icon(Icons.Default.Add,null);Text("添加动作")}};items(rows,key={it.id}){item->ListItem(headlineContent={Text(item.exerciseNameSnapshot)},supportingContent={Text("${item.defaultSets}组 · ${item.defaultWeightKg?:"—"}kg × ${item.defaultReps?:"—"}")},modifier=Modifier.clickable{editItem=item},trailingContent={Row{IconButton({change{repo.moveTrainingTemplateExercise(item,-1)}}){Icon(Icons.Default.ArrowUpward,"上移")};IconButton({change{repo.moveTrainingTemplateExercise(item,1)}}){Icon(Icons.Default.ArrowDownward,"下移")};IconButton({change{repo.dao.deleteTrainingTemplateExercise(item)}}){Icon(Icons.Default.Delete,"删除动作")}}})}}},confirmButton={TextButton({if(name.isNotBlank())change{repo.dao.updateTrainingTemplate(initial.copy(name=name.trim(),bodyParts=parts.trim(),notes=notes.trim()))};onClose()},enabled=name.isNotBlank()){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
    if(add)ExercisePicker(repo,onClose={add=false}){exercise->change{repo.addExerciseToTrainingTemplate(initial.id,exercise.id)};add=false}
    editItem?.let{item->TemplateExerciseDefaultsDialog(item,onClose={editItem=null}){updated->change{repo.dao.updateTrainingTemplateExercise(updated)};editItem=null}}
}

@Composable private fun TemplateExerciseDefaultsDialog(initial:TrainingTemplateExerciseEntity,onClose:()->Unit,onSave:(TrainingTemplateExerciseEntity)->Unit){
    var sets by remember{mutableStateOf(initial.defaultSets.toString())};var weight by remember{mutableStateOf(initial.defaultWeightKg?.toString()?:"")};var reps by remember{mutableStateOf(initial.defaultReps?.toString()?:"")};var notes by remember{mutableStateOf(initial.notes)}
    AlertDialog(onDismissRequest=onClose,title={Text(initial.exerciseNameSnapshot)},text={Column{OutlinedTextField(sets,{sets=it.filter(Char::isDigit)},label={Text("默认组数 1–20")},modifier=Modifier.fillMaxWidth());OutlinedTextField(weight,{weight=it.filter{c->c.isDigit()||c=='.'}},label={Text("默认重量 kg")},modifier=Modifier.fillMaxWidth());OutlinedTextField(reps,{reps=it.filter(Char::isDigit)},label={Text("默认次数")},modifier=Modifier.fillMaxWidth());OutlinedTextField(notes,{notes=it},label={Text("动作备注")},modifier=Modifier.fillMaxWidth())}},confirmButton={TextButton({val count=sets.toIntOrNull();if(count!=null&&count in 1..20)onSave(initial.copy(defaultSets=count,defaultWeightKg=weight.toDoubleOrNull()?.takeIf{it in 0.0..2000.0},defaultReps=reps.toIntOrNull()?.takeIf{it in 0..1000},defaultRir=null,notes=notes.trim()))},enabled=sets.toIntOrNull() in 1..20){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
}
