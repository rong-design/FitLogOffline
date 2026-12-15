@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class,androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.fitlog.offline.feature.training

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.InteractionThresholds
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.domain.TrainingCalculations
import com.fitlog.offline.domain.TrainingRecordRows
import com.fitlog.offline.domain.groupTimeText
import com.fitlog.offline.domain.sessionFact
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private typealias UndoHistory=com.fitlog.offline.session.SessionUndoHistory
private fun UndoEntry(label:String,undo:suspend ()->Unit,redo:suspend ()->Unit)=com.fitlog.offline.session.SessionUndoEntry(undo,redo,label)
@Composable private fun UndoRedoActions(history:UndoHistory,scope:kotlinx.coroutines.CoroutineScope){
    com.fitlog.offline.session.SessionUndoActions(history,scope)
}

internal data class ExerciseDisplayGroup(val key:String,val members:List<WorkoutExerciseEntity>)

internal fun exerciseDisplayGroups(rows:List<WorkoutExerciseEntity>):List<ExerciseDisplayGroup> {
    val result=mutableListOf<ExerciseDisplayGroup>()
    val ordered=rows.sortedWith(compareBy<WorkoutExerciseEntity>{it.orderIndex}.thenBy{it.id})
    val consumed=mutableSetOf<Long>()
    ordered.forEach { first->
        if(first.id in consumed)return@forEach
        val groupId=first.supersetGroupId
        if(groupId==null) {
            result+=ExerciseDisplayGroup("exercise-${first.id}",listOf(first))
            consumed+=first.id
        } else {
            val members=ordered.filter{it.supersetGroupId==groupId}
            result+=ExerciseDisplayGroup(
                if(members.size>1)"superset-$groupId" else "exercise-${first.id}",
                members
            )
            consumed+=members.map{it.id}
        }
    }
    return result
}

@Composable
fun TrainingFeature(app:FitLogApplication){
    val repo=remember{FitLogRepository(app.database)};val dao=repo.dao;val scope=rememberCoroutineScope();val storedSettings by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(initialValue=null);val settings=storedSettings?:UserSettings()
    var term by remember{mutableStateOf("")}
    var start by remember{mutableStateOf<Long?>(null)}
    var end by remember{mutableStateOf<Long?>(null)}
    var search by remember{mutableStateOf(false)}
    var datePick by remember{mutableIntStateOf(0)}
    val partOptions by dao.lookupOptions(LookupTypes.TRAINING_PART).collectAsStateWithLifecycle(emptyList());var active by remember{mutableStateOf<WorkoutEntity?>(null)};var detailWorkout by remember{mutableStateOf<WorkoutEntity?>(null)};var selectedParts by remember{mutableStateOf<Set<String>>(emptySet())}
    var manage by remember{mutableStateOf(false)};var manageParts by remember{mutableStateOf(false)};var templates by remember{mutableStateOf(false)};var addExercise by remember{mutableStateOf(false)};var addBeforeIndex by remember{mutableStateOf<Int?>(null)};var createWorkout by remember{mutableStateOf(false)};var templateSource by remember{mutableStateOf<WorkoutEntity?>(null)};var templateName by remember{mutableStateOf("")}
    val undoHistory=remember(app){app.undoStore.history("training")}
    LaunchedEffect(dao){dao.currentWorkout().collect{active=it}}
    var limit by remember(start,end,term,selectedParts){mutableIntStateOf(40)}
    val history by remember(start,end,term,limit,selectedParts){
        dao.history(start?:Long.MIN_VALUE,end?:Long.MAX_VALUE,term.trim(),limit+1,selectedParts.toList())
    }.collectAsStateWithLifecycle(emptyList())
    if(datePick!=0)com.fitlog.offline.ui.DateSelection((if(datePick==1)start else end)?:LocalDate.now().toEpochDay(),{datePick=0}){day->
        if(datePick==1){start=day;if(day>(end?:day))end=day}else{end=day;if(day<(start?:day))start=day}
        datePick=0
    }
    var pendingDelete by remember{mutableStateOf<WorkoutEntity?>(null)}
    var deletingWorkout by remember{mutableStateOf(false)}
    var deleteError by remember{mutableStateOf<String?>(null)}
    val current=active
    if(current==null)Scaffold(contentWindowInsets=WindowInsets(0,0,0,0),floatingActionButtonPosition=FabPosition.Start,floatingActionButton={FloatingActionButton({createWorkout=true}){Icon(Icons.Default.Add,"开始空白训练")}}){pad->Column(Modifier.fillMaxSize().padding(pad)){
        com.fitlog.offline.ui.PageHeader("训练"){IconButton({search=!search}){Icon(Icons.Default.Search,"查找训练")};UndoRedoActions(undoHistory,scope);IconButton({manage=true}){Icon(Icons.AutoMirrored.Filled.List,"动作库")};IconButton({templates=true}){Icon(Icons.Default.ContentCopy,"训练模板")}}
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){FilterChip(selectedParts.isEmpty(),{selectedParts=emptySet()},{Text("全部")});partOptions.forEach{option->FilterChip(option.name in selectedParts,{selectedParts=if(option.name in selectedParts)selectedParts-option.name else selectedParts+option.name},{Text(option.name)})};IconButton({manageParts=true}){Icon(Icons.Default.Settings,"管理训练部位")}}
        if(search){
            OutlinedTextField(term,{term=it},singleLine=true,placeholder={Text("训练或动作名称")},modifier=Modifier.padding(horizontal=16.dp).fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=12.dp)){
                TextButton({datePick=1}){Text(start?.let{LocalDate.ofEpochDay(it).toString()}?:"开始日期")}
                TextButton({datePick=2}){Text(end?.let{LocalDate.ofEpochDay(it).toString()}?:"结束日期")}
                TextButton({term="";start=null;end=null;selectedParts=emptySet()}){Text("清空筛选")}
            }
        }
        val shown=history.take(limit)
        if(shown.isEmpty())Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text(if(term.isBlank()&&start==null&&end==null&&selectedParts.isEmpty())"还没有训练记录，点击左下角开始。" else "没有符合筛选条件的训练记录")}
        else LazyColumn(contentPadding=PaddingValues(bottom=88.dp)){items(shown,key={it.id}){w->
            val performance by remember(w.id){dao.performanceRow(w.id)}.collectAsStateWithLifecycle(emptyList())
            val p=performance.firstOrNull()
            val screenWidthPx=with(LocalDensity.current){LocalConfiguration.current.screenWidthDp.dp.toPx()}
            val dismiss=rememberSwipeToDismissBoxState(
                confirmValueChange={value->if(value==SwipeToDismissBoxValue.EndToStart){pendingDelete=w;deleteError=null};false},
                positionalThreshold={InteractionThresholds.destructiveSwipe(screenWidthPx)}
            )
            SwipeToDismissBox(state=dismiss,modifier=Modifier.testTag("workout-history-${w.id}"),enableDismissFromStartToEnd=false,enableDismissFromEndToStart=true,backgroundContent={Box(Modifier.fillMaxSize().padding(horizontal=20.dp),contentAlignment=Alignment.CenterEnd){Icon(Icons.Default.Delete,"左滑后确认删除训练记录",tint=MaterialTheme.colorScheme.error)}},content={ListItem(headlineContent={Text(w.name,maxLines=2,overflow=TextOverflow.Ellipsis)},supportingContent={Column{Text("${LocalDate.ofEpochDay(w.dateEpochDay)} · 总时长 ${w.durationSeconds/60} 分钟");Text("正式 ${p?.formalDurationSeconds?.div(60)?.let{"$it 分钟"}?:"暂无"} · ${p?.workingSets?:0} 组 · ${p?.totalReps?:0} 次 · ${UnitConversions.oneDecimal(UnitConversions.weightFromKg(p?.volumeKg?:0.0,settings.weightUnit))} ${settings.weightUnit}",maxLines=1,overflow=TextOverflow.Ellipsis)}},modifier=Modifier.combinedClickable(onClick={detailWorkout=w},onLongClick={scope.launch{withContext(Dispatchers.IO){repo.duplicateWorkout(w.id,LocalDate.now().toEpochDay())};active=withContext(Dispatchers.IO){dao.activeWorkout()}}}),trailingContent={Icon(Icons.Default.ChevronRight,"查看训练详情")})});HorizontalDivider()
        }; if(history.size>limit)item{TextButton({limit+=40}){Text("加载更多")}}}
    }} else WorkoutEditor(current,repo,settings,keepScreenOn=storedSettings?.trainingKeepScreenOn==true,undoHistory=undoHistory,onWorkoutUpdated={updated->active=updated},onAdd={addBeforeIndex=null;addExercise=true},onAddBefore={we->addBeforeIndex=we.orderIndex;addExercise=true},onFinish={active=null})
    pendingDelete?.let{target->AlertDialog(onDismissRequest={if(!deletingWorkout)pendingDelete=null},title={Text("删除整次训练记录？")},text={Column{Text("${LocalDate.ofEpochDay(target.dateEpochDay)} · ${target.name}\n将删除本次训练及全部动作和训练组，删除后可以撤销。");deleteError?.let{Text(it,color=MaterialTheme.colorScheme.error)}}},confirmButton={TextButton({deletingWorkout=true;scope.launch{try{val snapshot=withContext(Dispatchers.IO){repo.deleteWorkout(target.id)};undoHistory.record(UndoEntry("删除训练记录",{repo.restoreWorkout(snapshot)},{repo.deleteWorkout(snapshot.workout.id)}));pendingDelete=null}catch(e:Exception){deleteError=e.message?:"删除失败，请重试"}finally{deletingWorkout=false}}},enabled=!deletingWorkout){Text(if(deletingWorkout)"正在删除…" else "确认删除")}},dismissButton={TextButton({pendingDelete=null},enabled=!deletingWorkout){Text("取消")}})}
    if(addExercise&&current!=null)ExercisePicker(repo,onClose={addExercise=false;addBeforeIndex=null}){ex->scope.launch{withContext(Dispatchers.IO){repo.addExercise(current.id,ex.id,addBeforeIndex)};addExercise=false;addBeforeIndex=null}}
    if(createWorkout)WorkoutInfoDialog(null,dao,onClose={createWorkout=false}){draft->scope.launch{withContext(Dispatchers.IO){repo.startWorkout(draft.name,draft.bodyParts,draft.dateEpochDay,draft.notes,null)};active=withContext(Dispatchers.IO){dao.activeWorkout()};createWorkout=false}}
    if(manage)ExerciseManager(repo){manage=false}
    if(manageParts)LookupOptionsDialog(dao,LookupTypes.TRAINING_PART,"训练部位"){manageParts=false}
    if(templates)TemplateManager(repo,undoHistory,onRestoreDefaults={scope.launch{app.restoreDefaultTemplates()}},onClose={templates=false}){id->scope.launch{withContext(Dispatchers.IO){repo.applyTrainingTemplate(id,LocalDate.now().toEpochDay())};active=withContext(Dispatchers.IO){dao.activeWorkout()};templates=false}}
    detailWorkout?.let{workout->WorkoutDetailDialog(workout,dao,onClose={detailWorkout=null},onSaveTemplate={templateSource=workout;templateName=workout.name}){scope.launch{withContext(Dispatchers.IO){repo.beginWorkoutEdit(workout.id)};active=withContext(Dispatchers.IO){dao.activeWorkout()};detailWorkout=null}}}
    templateSource?.let{source->AlertDialog(onDismissRequest={templateSource=null},title={Text("保存为训练模板")},text={OutlinedTextField(templateName,{templateName=it},label={Text("模板名称*")},singleLine=true)},confirmButton={TextButton({scope.launch{withContext(Dispatchers.IO){repo.saveWorkoutAsTemplate(source.id,templateName)};templateSource=null}},enabled=templateName.isNotBlank()){Text("保存")}},dismissButton={TextButton({templateSource=null}){Text("取消")}})}
}

@Composable private fun WorkoutEditor(workout:WorkoutEntity,repo:FitLogRepository,settings:UserSettings,keepScreenOn:Boolean,undoHistory:UndoHistory,onWorkoutUpdated:(WorkoutEntity)->Unit,onAdd:()->Unit,onAddBefore:(WorkoutExerciseEntity)->Unit,onFinish:suspend ()->Unit){
    TrainingScreenAwake(keepScreenOn)
    val context=LocalContext.current
    val model:TrainingWorkbenchViewModel=viewModel(key="workbench-${workout.id}",factory=TrainingWorkbenchViewModel.Factory(repo,workout.id,DeviceWorkoutClock(context),(context.applicationContext as FitLogApplication).writeStore.queue("training")))
    val settingsRepository=remember(context){SettingsRepository(context.applicationContext)}
    val undoStatus by undoHistory.state.collectAsStateWithLifecycle()
    val scope=rememberCoroutineScope()
    var editWorkout by remember{mutableStateOf(false)}
    var details by remember{mutableStateOf<TrainingSetEntity?>(null)}
    var detailsExercise by remember{mutableStateOf<ExerciseEntity?>(null)}
    var deleteSet by remember{mutableStateOf<TrainingSetEntity?>(null)}
    var deleteRound by remember{mutableStateOf<TrainingSetRoundEntity?>(null)}
    var menuGroup by remember{mutableStateOf<ExerciseDisplayGroup?>(null)}
    var removeMember by remember{mutableStateOf<WorkoutExerciseEntity?>(null)}
    var sorting by remember{mutableStateOf(false)}
    var sortBusy by remember{mutableStateOf(false)}
    var sortError by remember{mutableStateOf<String?>(null)}
    val workbench by model.state.collectAsStateWithLifecycle()
    val writeError by model.error.collectAsStateWithLifecycle()
    val groupIds=workbench.selectedGroup?.members.orEmpty().map{it.id}
    val focus=workbench.currentSet?.takeIf{settings.showWarmup||it.setType!="热身组"}
        ?:workbench.selectedSets.firstOrNull{!it.completed&&(settings.showWarmup||it.setType!="热身组")}
    var previous by remember(groupIds,focus?.setIndex){mutableStateOf(emptyList<PreviousValue>())}
    val targets=workbench.selectedSets.filter{it.setIndex==focus?.setIndex}.map{it.id}
    val roundInputs by remember(targets){repo.dao.watchRounds(targets)}.collectAsStateWithLifecycle(emptyList())
    LaunchedEffect(groupIds,focus?.setIndex,workbench.selectedSets,roundInputs,workout.dateEpochDay){
        previous=focus?.let{repo.previousValues(workout.id,groupIds,it.setIndex)}.orEmpty()
    }
    TrainingWorkbench(model,settings,onAdd,{editWorkout=true},onFinish,
        toolbar={
            if(!workout.completed&&!workout.editing)TrainingNotificationEntry(context.applicationContext as FitLogApplication,workout.id,settings.trainingLockScreenEnabled)
            IconButton({model.execute{withContext(Dispatchers.Main){check(undoHistory.undo()){undoHistory.state.value.error?:"撤销失败"}};repo.refreshIntervalAnchor(workout.id)}},enabled=undoStatus.undoCount>0&&!undoStatus.busy){Icon(Icons.AutoMirrored.Filled.Undo,"撤销")}
            IconButton({model.execute{withContext(Dispatchers.Main){check(undoHistory.redo()){undoHistory.state.value.error?:"重做失败"}};repo.refreshIntervalAnchor(workout.id)}},enabled=undoStatus.redoCount>0&&!undoStatus.busy){Icon(Icons.AutoMirrored.Filled.Redo,"反撤销")}
        },
        onUnitMenu={menuGroup=it},
        hasUnitHeader=previous.isNotEmpty(),
        unitHeader={group->
            var expanded by remember(group.key){mutableStateOf(false)}
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
                TextButton({expanded=!expanded},Modifier.weight(1f)){
                    Text("上次 · "+previous.firstOrNull()?.text(settings.weightUnit).orEmpty(),style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                TextButton({focus?.let{target->model.execute{repo.previousValues(workout.id,groupIds,target.setIndex,true)}}},enabled=previous.any{it.canFill}){Text("沿用上次")}
            }
            if(expanded)Column(Modifier.padding(horizontal=16.dp)){
                previous.forEach{Text(it.text(settings.weightUnit),style=MaterialTheme.typography.bodySmall)}
                Text("仅填入当前组空缺的重量和次数",style=MaterialTheme.typography.labelSmall)
            }
        },setDetails={set->scope.launch{detailsExercise=withContext(Dispatchers.IO){repo.recordExercise(set.workoutExerciseId)};details=set}},
        onDeleteRound={deleteRound=it},onDelete={deleteSet=it})
    if(sorting)WorkoutSortSheet(workbench.groups,sortBusy&&writeError==null,sortError?:writeError,{sorting=false},onRetry=if(writeError!=null)({model.retry()})else null){before,after->
        sortBusy=true;sortError=null
        model.execute{
            try{
                repo.reorderWorkoutUnits(workout.id,before,after)
                withContext(Dispatchers.Main){undoHistory.record(UndoEntry("调整动作顺序",{repo.reorderWorkoutUnits(workout.id,after,before)},{repo.reorderWorkoutUnits(workout.id,before,after)}))}
            }catch(e:IllegalArgumentException){withContext(Dispatchers.Main){sortError=e.message?:"动作列表已变化，请重新排序"}}
            finally{withContext(Dispatchers.Main){sortBusy=false}}
        }
    }
    menuGroup?.let{group->
        val first=group.members.first();val last=group.members.last();val superset=group.members.size>1
        val hasNext=workbench.exercises.any{it.orderIndex>last.orderIndex}
        ModalBottomSheet(onDismissRequest={menuGroup=null},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(if(superset)"超级组操作" else first.exerciseNameSnapshot,style=MaterialTheme.typography.titleLarge);if(superset)Text(group.members.joinToString(" ＋ "){it.exerciseNameSnapshot},style=MaterialTheme.typography.bodyMedium)};IconButton({menuGroup=null}){Icon(Icons.Default.Close,"关闭动作操作")}}
                ActionMenuRow("调整顺序",Icons.Default.Reorder){model.retainSelection(workbench.selectedGroup?.key);menuGroup=null;sortError=null;sorting=true}
                ActionMenuRow(if(superset)"将下一动作加入超级组" else "与下一动作组成超级组",Icons.Default.Link,enabled=hasNext){menuGroup=null;model.execute{if(superset)repo.extendSuperset(last)else repo.toggleSuperset(first)}}
                if(!hasNext)Text("后面暂无可加入的动作",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(superset)ActionMenuRow("解除超级组",Icons.Default.LinkOff){menuGroup=null;model.execute{repo.clearSuperset(workout.id,requireNotNull(first.supersetGroupId))}}
                ActionMenuRow("在此前添加动作",Icons.Default.Add){menuGroup=null;onAddBefore(first)}
                HorizontalDivider()
                Text(if(superset)"超级组统一步长" else "本动作重量步长",style=MaterialTheme.typography.labelLarge)
                val steps=group.members.map{settings.weightSteps[it.exerciseId?:group.key]?:2.5}
                if(steps.distinct().size>1)Text("当前各动作步长不同",style=MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(0.5,1.0,1.25,2.5,5.0).forEach{step->FilterChip(steps.all{it==step},{model.execute{group.members.forEach{settingsRepository.setWeightStep(it.exerciseId?:group.key,step)}};menuGroup=null},{Text("${preciseNumber(UnitConversions.weightFromKg(step,settings.weightUnit))} ${settings.weightUnit}")})}}
                HorizontalDivider()
                group.members.forEach{member->ActionMenuRow(if(superset)"删除「${member.exerciseNameSnapshot}」" else "删除动作",Icons.Default.Delete,destructive=true){menuGroup=null;removeMember=member}}
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    removeMember?.let{member->AlertDialog(onDismissRequest={removeMember=null},title={Text("删除「${member.exerciseNameSnapshot}」？")},text={Text("删除其全部训练组，可通过顶部撤销恢复。")},confirmButton={TextButton({removeMember=null;model.execute{val snapshot=repo.deleteWorkoutExercise(member);withContext(Dispatchers.Main){undoHistory.record(UndoEntry("删除动作",{repo.restoreWorkoutExercise(snapshot)},{repo.deleteWorkoutExercise(snapshot.exercise)}))}}}){Text("删除")}},dismissButton={TextButton({removeMember=null}){Text("取消")}})}
    if(editWorkout)WorkoutInfoDialog(workout,repo.dao,onClose={editWorkout=false}){updated->model.execute{repo.dao.updateWorkout(updated);withContext(Dispatchers.Main){onWorkoutUpdated(updated);editWorkout=false}}}
    details?.let{set->SetDetailsDialog(set,settings.weightUnit,detailsExercise,set.bodyweightSnapshotKg,onClose={details=null}){updated->
        model.execute{repo.updateSetDetails(updated);withContext(Dispatchers.Main){details=null}}
    }}
    deleteRound?.let{round->AlertDialog(onDismissRequest={deleteRound=null},title={Text("删除这一轮？")},confirmButton={TextButton({
        deleteRound=null;model.execute{repo.deleteSetRound(round);withContext(Dispatchers.Main){undoHistory.record(UndoEntry("删除轮次",{repo.restoreSetRound(round)},{repo.deleteSetRound(round)}))}}
    }){Text("删除")}},dismissButton={TextButton({deleteRound=null}){Text("取消")}})}
    deleteSet?.let{set->AlertDialog(onDismissRequest={deleteSet=null},title={Text("删除这组记录？")},text={Text("删除后可以撤销，超级组会删除本轮全部动作。")},confirmButton={TextButton({
        deleteSet=null;model.execute {
            val exercise=repo.dao.workoutExercise(set.workoutExerciseId)
            if(exercise?.supersetGroupId!=null) {
                val snapshot=repo.deleteSupersetRound(workout.id,exercise.supersetGroupId,set.setIndex)
                withContext(Dispatchers.Main){undoHistory.record(UndoEntry("删除超级组轮次",{repo.restoreSupersetRound(snapshot)},{repo.deleteSupersetRound(workout.id,exercise.supersetGroupId,set.setIndex)}))}
            }else repo.deleteSet(set.id)?.let{snapshot->withContext(Dispatchers.Main){undoHistory.record(UndoEntry("删除训练组",{repo.restoreSet(snapshot)},{repo.deleteSet(snapshot.id)}))}}
            repo.refreshIntervalAnchor(workout.id)
        }
    }){Text("删除")}},dismissButton={TextButton({deleteSet=null}){Text("取消")}})}
}

@Composable private fun SetDetailsDialog(initial:TrainingSetEntity,weightUnit:String,exercise:ExerciseEntity?,latestBodyKg:Double?,onClose:()->Unit,onSave:(TrainingSetEntity)->Unit){
    fun shown(value:Double?)=value?.let{UnitConversions.oneDecimal(UnitConversions.weightFromKg(it,weightUnit)).toString()}?:""
    var type by remember{mutableStateOf(initial.setType)};var left by remember{mutableStateOf(initial.leftReps?.toString()?:"")};var right by remember{mutableStateOf(initial.rightReps?.toString()?:"")};var notes by remember{mutableStateOf(initial.notes)};var separate by remember{mutableStateOf(initial.separateSides)};var belt by remember{mutableStateOf(initial.belt)};var gear by remember{mutableStateOf(initial.protectiveGear)};val bodySnapshot=initial.bodyweightSnapshotKg?:latestBodyKg
    AlertDialog(onDismissRequest=onClose,title={Text("第 ${initial.setIndex} 组详情")},text={LazyColumn{item{Text("组类型");Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("热身组","正式组","递增组","递减组","顶组","补量组","失败组","测试组").forEach{v->FilterChip(type==v,{type=v},{Text(v)})}};Text("重量与次数请在动作记录页直接修改",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=6.dp));Text("组时间：${initial.groupTimeSeconds.groupTimeText()}");Text("组时间为两组结束之间的时间，包含组间歇与做组时间。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant);if(exercise?.perSideWeight==true)Text("本动作按每侧重量记录",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(top=6.dp));ToggleRow("左右分开记录",separate){separate=it};if(separate)Row{OutlinedTextField(left,{left=it.filter(Char::isDigit)},label={Text("左侧次数")},modifier=Modifier.weight(1f));OutlinedTextField(right,{right=it.filter(Char::isDigit)},label={Text("右侧次数")},modifier=Modifier.weight(1f))};if(exercise?.weightedExercise==true){Text("负重动作 · 最近空腹体重：${shown(bodySnapshot).ifBlank{"暂无记录"}}${if(bodySnapshot==null)"" else weightUnit}",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=8.dp))};ToggleRow("使用腰带",belt){belt=it};ToggleRow("使用护具",gear){gear=it};OutlinedTextField(notes,{notes=it},label={Text("备注")},modifier=Modifier.fillMaxWidth())}}},confirmButton={TextButton({onSave(initial.copy(setType=type,rir=null,rpe=null,leftReps=if(separate)left.toIntOrNull()else null,rightReps=if(separate)right.toIntOrNull()else null,bodyweightSnapshotKg=if(exercise?.weightedExercise==true)bodySnapshot else null,assistanceKg=null,perSideWeight=exercise?.perSideWeight?:false,separateSides=separate,belt=belt,protectiveGear=gear,notes=notes))}){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
}

@Composable private fun ToggleRow(label:String,value:Boolean,onChange:(Boolean)->Unit){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(value,onChange)}}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun WorkoutInfoDialog(initial:WorkoutEntity?,dao:FitLogDao,onClose:()->Unit,onSave:(WorkoutEntity)->Unit){
    val base=initial?:WorkoutEntity(dateEpochDay=LocalDate.now().toEpochDay(),startedAt=System.currentTimeMillis())
    var manage by remember{mutableStateOf(false)}
    var options by remember(dao){mutableStateOf<List<LookupOptionEntity>>(emptyList())}
    LaunchedEffect(dao,manage){options=withContext(Dispatchers.IO){dao.lookupOptionsOnce(LookupTypes.TRAINING_PART).filter{!it.deleted}}}
    var date by remember{mutableStateOf(LocalDate.ofEpochDay(base.dateEpochDay).toString())}
    var selected by remember(base.id){mutableStateOf(base.bodyParts.split('、','＋',',').map{it.trim()}.filter{it.isNotBlank()}.toSet())}
    var notes by remember{mutableStateOf(base.notes)}
    val parsed=runCatching{LocalDate.parse(date).toEpochDay()}.getOrNull()
    AlertDialog(onDismissRequest=onClose,title={Text(if(initial==null)"开始空白训练" else "编辑训练资料")},text={
        LazyColumn(Modifier.heightIn(max=420.dp).testTag("workout-info-scroll"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item("date"){OutlinedTextField(date,{date=it},label={Text("日期 YYYY-MM-DD*")},singleLine=true,modifier=Modifier.fillMaxWidth())}
            item("part-label"){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("训练部位（可多选）",Modifier.weight(1f))
                    IconButton({manage=true}){Icon(Icons.Default.Settings,"管理训练部位")}
                }
            }
            item("parts"){
                FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    options.forEach{option->FilterChip(option.name in selected,
                        {selected=if(option.name in selected)selected-option.name else selected+option.name},
                        {Text(option.name)},modifier=Modifier.testTag("workout-part-${option.name}"))}
                }
            }
            item("name"){Text("训练名称：${selected.joinToString("＋").ifBlank{"请选择训练部位"}}",style=MaterialTheme.typography.bodyMedium)}
            item("notes"){OutlinedTextField(notes,{notes=it},label={Text("备注")},minLines=2,modifier=Modifier.fillMaxWidth())}
        }
    },confirmButton={TextButton({parsed?.let{day->
        val ordered=options.map{it.name}.filter{it in selected}
        onSave(base.copy(dateEpochDay=day,name=ordered.joinToString("＋"),bodyParts=ordered.joinToString("、"),notes=notes.trim(),readiness=null))
    }},enabled=parsed!=null&&selected.isNotEmpty()){Text(if(initial==null)"开始" else "保存")}},dismissButton={TextButton(onClose){Text("取消")}})
    if(manage)LookupOptionsDialog(dao,LookupTypes.TRAINING_PART,"训练部位"){manage=false}
}

@Composable private fun WorkoutDetailDialog(workout:WorkoutEntity,dao:FitLogDao,onClose:()->Unit,onSaveTemplate:()->Unit,onModify:()->Unit){
    var exercises by remember{mutableStateOf<List<WorkoutExerciseEntity>>(emptyList())};var sets by remember{mutableStateOf<List<TrainingSetEntity>>(emptyList())}
    var rows by remember{mutableStateOf<List<com.fitlog.offline.domain.TrainingRecordRow>>(emptyList())}
    LaunchedEffect(workout.id){
        val moves=dao.workoutExercisesOnce(workout.id)
        val records=moves.chunked(400).flatMap{chunk->dao.setsForExercisesOnce(chunk.map{it.id})}
        val rounds=records.chunked(400).flatMap{chunk->dao.roundsForSets(chunk.map{it.id})}
        exercises=moves
        sets=records
        rows=TrainingRecordRows.build(listOf(workout),moves,records,rounds)
    }
    val context=LocalContext.current
    val config by remember{SettingsRepository(context.applicationContext).settings}.collectAsStateWithLifecycle(UserSettings())
    val scope=rememberCoroutineScope()
    WorkoutHistoryPanel(workout,exercises,sets,rows,onClose,onSaveTemplate,onModify,config.weightUnit){
        scope.launch{com.fitlog.offline.ui.copyReport(context,dao.sessionFact(workout).summary(config))}
    }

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

@Composable private fun TemplateManager(repo:FitLogRepository,undoHistory:UndoHistory,onRestoreDefaults:()->Unit,onClose:()->Unit,onApply:(Long)->Unit){
    val templates by repo.dao.trainingTemplates().collectAsStateWithLifecycle(emptyList());val scope=rememberCoroutineScope();var edit by remember{mutableStateOf<TrainingTemplateEntity?>(null)}
    AlertDialog(onDismissRequest=onClose,title={Row(verticalAlignment=Alignment.CenterVertically){Text("训练模板",Modifier.weight(1f));UndoRedoActions(undoHistory,scope)}},confirmButton={TextButton(onClose){Text("关闭")}},text={LazyColumn(Modifier.heightIn(max=480.dp)){item{TextButton(onRestoreDefaults){Icon(Icons.Default.Restore,null);Text("恢复默认模板")}};if(templates.isEmpty())item{Box(Modifier.fillMaxWidth().height(120.dp),contentAlignment=Alignment.Center){Text("暂无训练模板")}}else items(templates,key={it.id}){t->ListItem(headlineContent={Text(t.name)},supportingContent={Text(t.bodyParts)},modifier=Modifier.clickable{onApply(t.id)},trailingContent={Row{IconButton({edit=t}){Icon(Icons.Default.Edit,"编辑")};IconButton({scope.launch(Dispatchers.IO){repo.duplicateTrainingTemplate(t.id)}}){Icon(Icons.Default.ContentCopy,"复制")};IconButton({scope.launch{repo.dao.setTrainingTemplateDeleted(t.id,true);undoHistory.record(UndoEntry("删除模板",{repo.dao.setTrainingTemplateDeleted(t.id,false)},{repo.dao.setTrainingTemplateDeleted(t.id,true)}))}}){Icon(Icons.Default.Delete,"删除")}}})}}})
    edit?.let{TemplateContentEditor(it,repo,undoHistory){edit=null}}
}

@Composable private fun TemplateContentEditor(initial:TrainingTemplateEntity,repo:FitLogRepository,undoHistory:UndoHistory,onClose:()->Unit){
    val scope=rememberCoroutineScope();var name by remember(initial.id){mutableStateOf(initial.name)};var parts by remember(initial.id){mutableStateOf(initial.bodyParts)};var notes by remember(initial.id){mutableStateOf(initial.notes)};var rows by remember{mutableStateOf<List<TrainingTemplateExerciseEntity>>(emptyList())};var refresh by remember{mutableIntStateOf(0)};var editItem by remember{mutableStateOf<TrainingTemplateExerciseEntity?>(null)};var add by remember{mutableStateOf(false)}
    fun change(block:suspend ()->Unit){scope.launch{withContext(Dispatchers.IO){block()};refresh++}}
    LaunchedEffect(initial.id,refresh){rows=withContext(Dispatchers.IO){repo.dao.trainingTemplateExercises(initial.id)}}
    AlertDialog(onDismissRequest=onClose,title={Row(verticalAlignment=Alignment.CenterVertically){Text("编辑训练模板",Modifier.weight(1f));UndoRedoActions(undoHistory,scope)}},text={LazyColumn(Modifier.heightIn(max=520.dp)){item{OutlinedTextField(name,{name=it},label={Text("模板名称*")},modifier=Modifier.fillMaxWidth());OutlinedTextField(parts,{parts=it},label={Text("训练部位")},modifier=Modifier.fillMaxWidth());OutlinedTextField(notes,{notes=it},label={Text("备注")},modifier=Modifier.fillMaxWidth());Button({add=true},Modifier.fillMaxWidth().padding(vertical=8.dp)){Icon(Icons.Default.Add,null);Text("添加动作")}};items(rows,key={it.id}){item->ListItem(headlineContent={Text(item.exerciseNameSnapshot)},supportingContent={Text("${item.defaultSets}组 · ${item.defaultWeightKg?:"未记录"}kg × ${item.defaultReps?:"未记录"}${if(item.supersetGroupId!=null)" · 超级组" else ""}")},modifier=Modifier.clickable{editItem=item},trailingContent={Row{IconButton({change{repo.moveTrainingTemplateExercise(item,-1)}}){Icon(Icons.Default.ArrowUpward,"上移")};IconButton({change{repo.moveTrainingTemplateExercise(item,1)}}){Icon(Icons.Default.ArrowDownward,"下移")};IconButton({scope.launch{repo.dao.deleteTrainingTemplateExercise(item);undoHistory.record(UndoEntry("删除模板动作",{repo.dao.insertTrainingTemplateExercise(item)},{repo.dao.deleteTrainingTemplateExercise(item)}));refresh++}}){Icon(Icons.Default.Delete,"删除动作")}}})}}},confirmButton={TextButton({if(name.isNotBlank())change{repo.dao.updateTrainingTemplate(initial.copy(name=name.trim(),bodyParts=parts.trim(),notes=notes.trim()))};onClose()},enabled=name.isNotBlank()){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
    if(add)ExercisePicker(repo,onClose={add=false}){exercise->change{repo.addExerciseToTrainingTemplate(initial.id,exercise.id)};add=false}
    editItem?.let{item->TemplateExerciseDefaultsDialog(item,onClose={editItem=null}){updated->change{repo.dao.updateTrainingTemplateExercise(updated)};editItem=null}}
}

@Composable private fun TemplateExerciseDefaultsDialog(initial:TrainingTemplateExerciseEntity,onClose:()->Unit,onSave:(TrainingTemplateExerciseEntity)->Unit){
    var sets by remember(initial.id){mutableStateOf(initial.defaultSets.toString())};var weight by remember(initial.id){mutableStateOf(initial.defaultWeightKg?.toString()?:"")};var reps by remember(initial.id){mutableStateOf(initial.defaultReps?.toString()?:"")};var notes by remember(initial.id){mutableStateOf(initial.notes)}
    AlertDialog(onDismissRequest=onClose,title={Text(initial.exerciseNameSnapshot)},text={Column{OutlinedTextField(sets,{sets=it.filter(Char::isDigit)},label={Text("默认组数 1–20")},modifier=Modifier.fillMaxWidth());OutlinedTextField(weight,{weight=it.filter{c->c.isDigit()||c=='.'}},label={Text("默认重量 kg")},modifier=Modifier.fillMaxWidth());OutlinedTextField(reps,{reps=it.filter(Char::isDigit)},label={Text("默认次数")},modifier=Modifier.fillMaxWidth());OutlinedTextField(notes,{notes=it},label={Text("动作备注")},modifier=Modifier.fillMaxWidth())}},confirmButton={TextButton({val count=sets.toIntOrNull();if(count!=null&&count in 1..20)onSave(initial.copy(defaultSets=count,defaultWeightKg=weight.toDoubleOrNull()?.takeIf{it in 0.0..2000.0},defaultReps=reps.toIntOrNull()?.takeIf{it in 0..1000},defaultRir=null,notes=notes.trim()))},enabled=sets.toIntOrNull() in 1..20){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
}

@Composable private fun ActionMenuRow(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,enabled:Boolean=true,destructive:Boolean=false,onClick:()->Unit){
    Surface(onClick=onClick,enabled=enabled,shape=MaterialTheme.shapes.small,color=if(destructive)MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,contentColor=if(destructive)MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){
        Row(Modifier.padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Icon(icon,null,Modifier.size(20.dp));Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge);Icon(Icons.Default.ChevronRight,null,Modifier.size(20.dp))
        }
    }
}
