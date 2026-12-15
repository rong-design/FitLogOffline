@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class,androidx.compose.foundation.ExperimentalFoundationApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.fitlog.offline.feature.nutrition
import androidx.room.withTransaction

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fitlog.offline.feature.training.RepeatAdjustButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.InteractionThresholds
import com.fitlog.offline.domain.Nutrition
import com.fitlog.offline.domain.NutritionCalculations
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

private val meals=listOf("早餐","上午加餐","午餐","下午加餐","晚餐","夜间加餐","未分类")
private data class CopyRequest(val sourceDay:Long,val targetDay:Long,val meal:String?=null)
private typealias NutritionUndoHistory=com.fitlog.offline.session.SessionUndoHistory
private fun NutritionUndoEntry(undo:suspend ()->Unit,redo:suspend ()->Unit)=com.fitlog.offline.session.SessionUndoEntry(undo,redo,"饮食操作")
@Composable private fun NutritionUndoActions(history:NutritionUndoHistory,scope:kotlinx.coroutines.CoroutineScope){
    com.fitlog.offline.session.SessionUndoActions(history,scope)
}

@Composable fun NutritionFeature(app:FitLogApplication){
    val repo=remember{FitLogRepository(app.database)}
    val settings by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings())
    val factory=remember(app){NutritionWorkbenchViewModel.Factory(repo,app.writeStore.queue("nutrition"),app.undoStore.history("nutrition"))}
    val model:NutritionWorkbenchViewModel=viewModel(key="nutrition-workbench",factory=factory)
    val day by model.day.collectAsStateWithLifecycle();val selectedMeal by model.meal.collectAsStateWithLifecycle()
    val entries by model.entries.collectAsStateWithLifecycle();val pending by model.pending.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle();val undo by model.undo.state.collectAsStateWithLifecycle()
    val options by repo.dao.lookupOptions(LookupTypes.MEAL).collectAsStateWithLifecycle(emptyList())
    val names=(options.map{it.name}+entries.map{it.meal}).distinct()
    LaunchedEffect(names){if(selectedMeal !in names&&names.isNotEmpty())model.selectMeal(names.first())}
    val group=entries.filter{it.meal==selectedMeal};val today=com.fitlog.offline.ui.todayEpoch()
    LaunchedEffect(today){model.followToday(today)}
    var addMeal by rememberSaveable{mutableStateOf<String?>(null)};var manage by remember{mutableStateOf(false)}
    var manageMeals by remember{mutableStateOf(false)};var templates by remember{mutableStateOf(false)}
    var calendar by remember{mutableStateOf(false)};var historyCopy by remember{mutableStateOf(false)}
    var copyRequest by remember{mutableStateOf<CopyRequest?>(null)};var templateName by remember{mutableStateOf<String?>(null)}
    var editing by remember{mutableStateOf<FoodEntryEntity?>(null)};var deleting by remember{mutableStateOf<FoodEntryEntity?>(null)}
    val scope=rememberCoroutineScope();val snack=remember{SnackbarHostState()}
    Scaffold(topBar={com.fitlog.offline.ui.PageHeader("饮食"){
        IconButton({model.undo()},enabled=undo.undoCount>0&&!undo.busy){Icon(Icons.AutoMirrored.Filled.Undo,"撤销")}
        IconButton({model.redo()},enabled=undo.redoCount>0&&!undo.busy){Icon(Icons.AutoMirrored.Filled.Redo,"重做")}
        Box{var menu by remember{mutableStateOf(false)};IconButton({menu=true}){Icon(Icons.Default.MoreHoriz,"饮食工具")}
            DropdownMenu(menu,{menu=false}){
                DropdownMenuItem({Text("食材库")},{manage=true;menu=false})
                DropdownMenuItem({Text("管理餐次")},{manageMeals=true;menu=false})
                DropdownMenuItem({Text("饮食模板")},{templates=true;menu=false})
                DropdownMenuItem({Text("复制历史饮食")},{historyCopy=true;menu=false})
                DropdownMenuItem({Text("保存当天为模板")},{templateName="";menu=false},enabled=entries.isNotEmpty())
            }}
    }},snackbarHost={SnackbarHost(snack)},contentWindowInsets=WindowInsets(0,0,0,0)){pad->
        LazyColumn(Modifier.fillMaxSize().padding(pad),contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            item{Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){IconButton({model.selectDay(day-1)}){Icon(Icons.Default.ChevronLeft,"前一天")};TextButton({calendar=true}){Text(LocalDate.ofEpochDay(day).toString(),style=MaterialTheme.typography.titleMedium)};IconButton({model.selectDay(day+1)}){Icon(Icons.Default.ChevronRight,"后一天")}}}
            item{Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerHigh)){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("全天摄入",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${UnitConversions.energyFromKcal(entries.sumOf{it.actualKcal},settings.energyUnit).toInt()} ${settings.energyUnit}",style=MaterialTheme.typography.headlineLarge,color=MaterialTheme.colorScheme.primary)
                LinearProgressIndicator(progress={(entries.sumOf{it.actualKcal}/settings.calorieGoal.coerceAtLeast(1)).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                Text("目标 ${UnitConversions.energyFromKcal(settings.calorieGoal.toDouble(),settings.energyUnit).toInt()} ${settings.energyUnit} · ${entries.size} 项食材",style=MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    listOf("蛋白" to entries.sumOf{it.actualProtein},"碳水" to entries.sumOf{it.actualCarbs},"脂肪" to entries.sumOf{it.actualFat}).forEach{(label,value)->Column{Text("${value.toInt()} g",style=MaterialTheme.typography.titleMedium);Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}}
                }
                val sodium=if(entries.isEmpty()||entries.any{it.actualSodium==null})"未完整记录"else "${entries.sumOf{it.actualSodium?:0.0}.toInt()} mg"
                Text("纤维 ${entries.sumOf{it.actualFiber}.toInt()} g · 钠 $sodium",style=MaterialTheme.typography.bodySmall)
            }}}
            item{Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){names.forEach{meal->FilterChip(selectedMeal==meal,{model.selectMeal(meal)},{Text("$meal ${entries.count{it.meal==meal}}")})}}}
            item{Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(selectedMeal,style=MaterialTheme.typography.titleLarge);Text("${UnitConversions.energyFromKcal(group.sumOf{it.actualKcal},settings.energyUnit).toInt()} ${settings.energyUnit} · 蛋白 ${group.sumOf{it.actualProtein}.toInt()} g",style=MaterialTheme.typography.bodySmall)};TextButton({copyRequest=if(day<today)CopyRequest(day,today,null)else CopyRequest(day-1,day,null)}){Icon(Icons.Default.ContentCopy,null,Modifier.size(16.dp));Text("复制全天")}}}
            if(pending>0)item{Text("正在保存 $pending 项…",style=MaterialTheme.typography.bodySmall)}
            (error?:undo.error)?.let{message->item{Row(verticalAlignment=Alignment.CenterVertically){Text(message,color=MaterialTheme.colorScheme.error,modifier=Modifier.weight(1f));if(error!=null)TextButton({model.retry()}){Text("重试")}}}}
            if(group.isEmpty())item{OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text("这一餐还没有记录",style=MaterialTheme.typography.titleMedium);Text("添加后可直接加减重量，营养同步计算",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=8.dp))}}}
            items(group,key={it.id}){entry->
                val width=with(LocalDensity.current){LocalConfiguration.current.screenWidthDp.dp.toPx()}
                val dismiss=rememberSwipeToDismissBoxState(confirmValueChange={if(it==SwipeToDismissBoxValue.EndToStart)deleting=entry;false},positionalThreshold={InteractionThresholds.destructiveSwipe(width)})
                SwipeToDismissBox(state=dismiss,enableDismissFromStartToEnd=false,backgroundContent={Box(Modifier.fillMaxSize(),contentAlignment=Alignment.CenterEnd){Icon(Icons.Default.Delete,"删除食材",tint=MaterialTheme.colorScheme.error)}},content={
                    Card(Modifier.fillMaxWidth()){Column(Modifier.padding(horizontal=12.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                            Column(Modifier.weight(1f).combinedClickable(onClick={editing=entry},onLongClick={deleting=entry})){
                                Text(entry.foodNameSnapshot,modifier=Modifier.testTag("food-name-${entry.id}"),style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                                Text("${entry.stateSnapshot} · ${UnitConversions.energyFromKcal(entry.actualKcal,settings.energyUnit).toInt()} ${settings.energyUnit}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                            InlineFoodGrams(entry,settings.foodUnit,model)
                        }

                    }}
                })
            }
            item{Button({addMeal=selectedMeal},Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=selectedMeal in options.map{it.name}){Icon(Icons.Default.Add,null);Text("添加到$selectedMeal")}}
        }
    }
    addMeal?.let{meal->val targetDay=day;FoodPicker(repo,meal,{addMeal=null}){food->model.add(food,targetDay,meal);scope.launch{snack.showSnackbar("已添加 ${food.name}，可继续添加")}}}
    deleting?.let{entry->AlertDialog(onDismissRequest={deleting=null},title={Text("删除 ${entry.foodNameSnapshot}？")},text={Text("删除后可通过顶部撤销恢复。")},confirmButton={TextButton({model.remove(entry);deleting=null}){Text("删除")}},dismissButton={TextButton({deleting=null}){Text("取消")}})}
    if(manage)FoodManager(repo){manage=false}
    if(manageMeals)MealCategoryManager(repo){manageMeals=false}
    if(templates)MealTemplateManager(repo,model.undo,{scope.launch{app.restoreDefaultTemplates()}},{templates=false}){id->val target=day;model.change(target){repo.applyMealTemplate(id,target,CopyMode.APPEND)};templates=false}
    if(historyCopy)HistoryCopyDialog(day,names,{historyCopy=false}){source,meal->copyRequest=CopyRequest(source,day,meal);historyCopy=false}
    copyRequest?.let{request->CopyPreviewDialog(repo,request,settings.energyUnit,{app.writeStore.queue("nutrition").flush()},{copyRequest=null}){mode,source,target->
        model.change(request.targetDay){
            suspend fun read(day:Long)=repo.dao.foodEntriesOnce(day).filter{request.meal==null||it.meal==request.meal}
            require(read(request.sourceDay)==source&&read(request.targetDay)==target){"饮食记录已变化，请重新预览后复制"}
            if(request.meal==null)repo.copyFoodDay(request.sourceDay,request.targetDay,mode)else repo.copyFoodMeal(request.sourceDay,request.targetDay,request.meal,mode)}
        copyRequest=null
    }}
    if(calendar)NutritionCalendarDialog(repo.dao,day,settings.calorieGoal,{calendar=false}){model.selectDay(it);calendar=false}
    templateName?.let{name->AlertDialog(onDismissRequest={templateName=null},title={Text("保存饮食模板")},text={OutlinedTextField(name,{templateName=it},label={Text("模板名称")})},confirmButton={TextButton({val target=day;val title=templateName!!;app.writeStore.queue("nutrition").submit{repo.saveDayAsMealTemplate(target,title)};templateName=null},enabled=name.isNotBlank()){Text("保存")}},dismissButton={TextButton({templateName=null}){Text("取消")}})}
    editing?.let{FoodEntryEditor(it,settings.foodUnit,names,{editing=null}){updated->model.edit(updated);editing=null}}
}

@Composable private fun CopyPreviewDialog(repo:FitLogRepository,request:CopyRequest,unit:String,awaitWrites:suspend ()->Unit,onClose:()->Unit,onMode:(CopyMode,List<FoodEntryEntity>,List<FoodEntryEntity>)->Unit){
    var source by remember(request){mutableStateOf<List<FoodEntryEntity>?>(null)}
    var target by remember(request){mutableStateOf<List<FoodEntryEntity>>(emptyList())};var replace by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf<String?>(null)}
    LaunchedEffect(request){try{awaitWrites();repo.db.withTransaction{repo.dao.foodEntriesOnce(request.sourceDay) to repo.dao.foodEntriesOnce(request.targetDay)}.let{(a,b)->source=a.filter{request.meal==null||it.meal==request.meal};target=b.filter{request.meal==null||it.meal==request.meal}}}catch(e:Exception){error="请先完成本机保存，再重新预览"}}
    AlertDialog(onDismissRequest=onClose,title={Text(if(replace)"确认覆盖" else "复制预览")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("${LocalDate.ofEpochDay(request.sourceDay)} → ${LocalDate.ofEpochDay(request.targetDay)} · ${request.meal?:"全天"}")
        val rows=source
        if(error!=null)Text(error.orEmpty())else if(rows==null)CircularProgressIndicator()else{
            Text("来源 ${rows.size} 项 · ${UnitConversions.energyFromKcal(rows.sumOf{it.actualKcal},unit).toInt()} $unit")
            LazyColumn(Modifier.heightIn(max=240.dp)){items(rows,key={it.id}){Text("${it.meal} · ${it.foodNameSnapshot} ${it.grams}g",Modifier.padding(vertical=4.dp))}}
        }
        Text("目标已有 ${target.size} 项。${if(replace)"将替换这些记录" else "追加会保留已有记录"}。完成后可撤销。")
    }},confirmButton={TextButton({onMode(if(replace)CopyMode.REPLACE else CopyMode.APPEND,source.orEmpty(),target)},enabled=source?.isNotEmpty()==true&&request.sourceDay!=request.targetDay){Text(if(replace)"确认覆盖" else "追加")}},dismissButton={Row{TextButton(onClose){Text("取消")};if(!replace)TextButton({replace=true},enabled=source?.isNotEmpty()==true){Text("覆盖…")}}})
}

@Composable private fun MealGroupHeader(
    meal:String,
    group:List<FoodEntryEntity>,
    expanded:Boolean,
    energyUnit:String,
    canCopy:Boolean,
    canAdd:Boolean,
    onToggle:()->Unit,
    onCopy:()->Unit,
    onAdd:()->Unit
){
    Surface(color=MaterialTheme.colorScheme.background){
        Surface(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),shape=MaterialTheme.shapes.medium,tonalElevation=3.dp){
            Row(Modifier.fillMaxWidth().padding(start=12.dp,end=4.dp,top=4.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f).clickable(onClick=onToggle)){
                    Text(meal,style=MaterialTheme.typography.titleMedium)
                    Text("${UnitConversions.energyFromKcal(group.sumOf{it.actualKcal},energyUnit).toInt()} $energyUnit · 碳水 ${group.sumOf{it.actualCarbs}.toInt()}g · 蛋白 ${group.sumOf{it.actualProtein}.toInt()}g · 脂肪 ${group.sumOf{it.actualFat}.toInt()}g${if(expanded)"" else " · 蛋白 ${group.sumOf{it.actualProtein}.toInt()} g"}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
                IconButton(onToggle){Icon(if(expanded)Icons.Default.ExpandLess else Icons.Default.ExpandMore,if(expanded)"折叠$meal" else "展开$meal")}
                if(canCopy)IconButton(onCopy){Icon(Icons.Default.ContentCopy,"复制前日$meal")}
                if(canAdd)IconButton(onAdd){Icon(Icons.Default.Add,"添加到$meal")}
            }
        }
    }
}

@Composable private fun NutritionCalendarDialog(dao:FitLogDao,selectedDay:Long,calorieGoal:Int,onClose:()->Unit,onPick:(Long)->Unit){
    var month by remember{mutableStateOf(YearMonth.from(LocalDate.ofEpochDay(selectedDay)))}
    val first=month.atDay(1)
    val summaries by remember(month){dao.nutritionSummaries(first.toEpochDay(),month.atEndOfMonth().toEpochDay())}.collectAsStateWithLifecycle(emptyList())
    val byDay=summaries.associateBy{it.dateEpochDay}
    val cells=List<LocalDate?>(first.dayOfWeek.value-1){null}+(1..month.lengthOfMonth()).map{month.atDay(it)}
    AlertDialog(
        onDismissRequest=onClose,
        title={Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            IconButton({month=month.minusMonths(1)}){Icon(Icons.Default.ChevronLeft,"上个月")}
            Text("${month.year} 年 ${month.monthValue} 月",style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
            IconButton({month=month.plusMonths(1)}){Icon(Icons.Default.ChevronRight,"下个月")}
        }},
        text={Column{
            Row(Modifier.fillMaxWidth()){listOf("一","二","三","四","五","六","日").forEach{label->Text(label,textAlign=androidx.compose.ui.text.style.TextAlign.Center,style=MaterialTheme.typography.labelMedium,modifier=Modifier.weight(1f))}}
            cells.chunked(7).forEach{week->
                Row(Modifier.fillMaxWidth()){
                    week.forEach{date->
                        Box(Modifier.weight(1f).padding(2.dp),contentAlignment=Alignment.Center){
                            if(date!=null){
                                val ratio=byDay[date.toEpochDay()]?.kcal?.div(calorieGoal.coerceAtLeast(1))
                                val color=when{ratio==null->Color.Transparent;ratio>1.10->Color(0xFFE53935).copy(alpha=.30f);ratio<.90->Color(0xFFF9A825).copy(alpha=.30f);else->Color(0xFF43A047).copy(alpha=.30f)}
                                Surface(onClick={onPick(date.toEpochDay())},color=color,shape=MaterialTheme.shapes.small,border=if(date.toEpochDay()==selectedDay)BorderStroke(2.dp,MaterialTheme.colorScheme.primary)else null,modifier=Modifier.size(38.dp)){Box(contentAlignment=Alignment.Center){Text(date.dayOfMonth.toString())}}
                            }
                        }
                    }
                    repeat(7-week.size){Spacer(Modifier.weight(1f))}
                }
            }
            Text("绿色：目标 90%–110%　黄色：偏低　红色：偏高",style=MaterialTheme.typography.labelSmall,modifier=Modifier.padding(top=8.dp))
        }},
        confirmButton={TextButton({onPick(LocalDate.now().toEpochDay())}){Text("今天")}},
        dismissButton={TextButton(onClose){Text("关闭")}}
    )
}

@Composable private fun FoodPicker(repo:FitLogRepository,meal:String,onClose:()->Unit,onPick:(FoodIngredientEntity)->Unit){
    var q by remember{mutableStateOf("")};var rows by remember{mutableStateOf<List<FoodIngredientEntity>>(emptyList())};var action by remember{mutableStateOf<FoodIngredientEntity?>(null)};var edit by remember{mutableStateOf<FoodIngredientEntity?>(null)};var refresh by remember{mutableIntStateOf(0)};val scope=rememberCoroutineScope()
    var mode by rememberSaveable{mutableStateOf("全部")};var limit by remember{mutableIntStateOf(60)}
    LaunchedEffect(q,refresh,mode,limit){rows=withContext(Dispatchers.IO){repo.dao.pickerFoods(q,mode,limit)}}
    AlertDialog(onDismissRequest=onClose,title={Text("添加到$meal")},confirmButton={},dismissButton={TextButton(onClose){Text("关闭")}},text={Column{
        Row(verticalAlignment=Alignment.CenterVertically){Text("点击添加，长按可修改或复制新增",style=MaterialTheme.typography.bodySmall,modifier=Modifier.weight(1f));TextButton({edit=FoodIngredientEntity(id="",name="",category="自定义",kcal100=0.0,protein100=0.0,carbs100=0.0,fat100=0.0,fiber100=0.0,source="用户录入",builtIn=false,userCreated=true)}){Text("新增")}}
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("全部","最近","常用","收藏").forEach{value->FilterChip(mode==value,{mode=value;limit=60},{Text(value)})}}
        OutlinedTextField(q,{q=it},label={Text("名称、别名或拼音")},leadingIcon={Icon(Icons.Default.Search,null)},modifier=Modifier.testTag("food-search"));LazyColumn(Modifier.heightIn(max=500.dp)){items(rows,key={it.id}){f->ListItem(headlineContent={Text(f.name,maxLines=2,overflow=TextOverflow.Ellipsis)},supportingContent={Text("${f.state} · 能量 ${UnitConversions.energyFromKcal(f.kcal100,"kJ").toInt()} kJ/100g · 钠 ${f.sodium100?.toInt()?.let{"$it mg"}?:"暂无"}",maxLines=1,overflow=TextOverflow.Ellipsis)},modifier=Modifier.testTag("food-${f.id}").combinedClickable(onClick={onPick(f)},onLongClick={action=f}),trailingContent={IconButton({scope.launch{withContext(Dispatchers.IO){repo.dao.food(f.id)?.let{repo.dao.updateFood(it.copy(favorite=!it.favorite))}};refresh++}}){Icon(if(f.favorite)Icons.Default.Star else Icons.Default.StarBorder,if(f.favorite)"取消收藏" else "收藏食材")}})};if(rows.size>=limit)item{TextButton({limit+=60}){Text("显示更多食材")}}}
    }})
    action?.let{f->AlertDialog(onDismissRequest={action=null},title={Text(f.name,maxLines=2)},text={Text("修改内置食材时会另存为自定义食材，不改变原始食材。")},confirmButton={TextButton({edit=if(f.builtIn)f.copy(id="",name="${f.name}（自定义）",builtIn=false,userCreated=true)else f;action=null}){Text("修改")}},dismissButton={Row{TextButton({scope.launch{val copied=withContext(Dispatchers.IO){repo.copyFood(f.id)};q=copied?.name.orEmpty();refresh++};action=null}){Text("复制新增")};TextButton({action=null}){Text("取消")}}})}
    edit?.let{draft->FoodEditor(draft,{edit=null}){saved->scope.launch{withContext(Dispatchers.IO){repo.saveCustomFood(saved)};q=saved.name;refresh++};edit=null}}
}

@Composable private fun InlineFoodGrams(entry:FoodEntryEntity,unit:String,model:NutritionWorkbenchViewModel){
    val revision by model.editRevision.collectAsStateWithLifecycle()
    var value by rememberSaveable(entry.id,unit,revision){mutableStateOf<String?>(null)}
    val shown=value?:UnitConversions.oneDecimal(UnitConversions.foodFromGrams(entry.grams,unit)).toString()
    val amount=shown.toDoubleOrNull()?.let{UnitConversions.foodToGrams(it,unit)}
    val invalid=value!=null&&(amount==null||!amount.isFinite()||amount !in 0.1..100000.0)
    Column {
        Row(verticalAlignment=Alignment.CenterVertically){
            RepeatAdjustButton(false,"食材重量"){value=null;model.adjust(entry,-UnitConversions.foodToGrams(if(unit=="oz")0.5 else 10.0,unit))}
            androidx.compose.foundation.text.BasicTextField(shown,{text->value=text;text.toDoubleOrNull()?.let{UnitConversions.foodToGrams(it,unit)}?.takeIf{it.isFinite()&&it in 0.1..100000.0}?.let{model.grams(entry,it)}},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),textStyle=MaterialTheme.typography.titleMedium.copy(color=MaterialTheme.colorScheme.onSurface,textAlign=androidx.compose.ui.text.style.TextAlign.Center),modifier=Modifier.width((56*LocalDensity.current.fontScale.coerceAtMost(1.5f)).dp).heightIn(min=48.dp).semantics{contentDescription="食材重量"},decorationBox={inner->Box(Modifier.fillMaxWidth().heightIn(min=48.dp),contentAlignment=Alignment.Center){inner()}})
            Text(unit,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            RepeatAdjustButton(true,"食材重量"){value=null;model.adjust(entry,UnitConversions.foodToGrams(if(unit=="oz")0.5 else 10.0,unit))}
        }
        if(invalid)Text("请输入有效重量",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.error)
    }
}

@Composable private fun FoodEntryEditor(initial:FoodEntryEntity,foodUnit:String,mealNames:List<String>,onClose:()->Unit,onSave:(FoodEntryEntity)->Unit){var amount by remember{mutableStateOf(UnitConversions.oneDecimal(UnitConversions.foodFromGrams(initial.grams,foodUnit)).toString())};var meal by remember{mutableStateOf(initial.meal)};var notes by remember{mutableStateOf(initial.notes)};AlertDialog(onDismissRequest=onClose,title={Text(initial.foodNameSnapshot)},text={Column{OutlinedTextField(amount,{amount=it.filter{c->c.isDigit()||c=='.'}},label={Text("重量 $foodUnit")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal));Text("餐次");Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){mealNames.forEach{m->FilterChip(meal==m,{meal=m},{Text(m)})}};OutlinedTextField(notes,{notes=it},label={Text("备注")})}},confirmButton={TextButton({amount.toDoubleOrNull()?.let{UnitConversions.foodToGrams(it,foodUnit)}?.takeIf{it in 0.1..100000.0}?.let{g->val n=NutritionCalculations.forWeight(Nutrition(initial.kcal100Snapshot,initial.protein100Snapshot,initial.carbs100Snapshot,initial.fat100Snapshot,initial.fiber100Snapshot,initial.sodium100Snapshot),g);onSave(initial.copy(grams=g,meal=meal,notes=notes,actualKcal=n.kcal,actualProtein=n.protein,actualCarbs=n.carbs,actualFat=n.fat,actualFiber=n.fiber,actualSodium=n.sodium,updatedAt=System.currentTimeMillis()))}}){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})}

@Composable private fun CopyModeDialog(onClose:()->Unit,onMode:(CopyMode)->Unit){
    var confirmReplace by remember{mutableStateOf(false)}
    AlertDialog(onDismissRequest=onClose,title={Text(if(confirmReplace)"再次确认覆盖" else "复制饮食记录")},text={Text(if(confirmReplace)"覆盖会先删除目标范围内现有饮食，再复制来源记录。完成后可在短时间内撤销。" else "默认追加到目标日期；如果目标已有数据，也可选择覆盖。")},confirmButton={if(confirmReplace)TextButton({onMode(CopyMode.REPLACE)}){Text("确认覆盖",color=MaterialTheme.colorScheme.error)}else TextButton({onMode(CopyMode.APPEND)}){Text("追加")}},dismissButton={Row{TextButton(onClose){Text("取消")};if(!confirmReplace)TextButton({confirmReplace=true}){Text("覆盖")}}})
}

@Composable private fun HistoryCopyDialog(targetDay:Long,mealNames:List<String>,onClose:()->Unit,onCopy:(Long,String?)->Unit){var source by remember{mutableStateOf(LocalDate.ofEpochDay(targetDay-1).toString())};var meal by remember{mutableStateOf("全天")};val parsed=runCatching{LocalDate.parse(source).toEpochDay()}.getOrNull();AlertDialog(onDismissRequest=onClose,title={Text("复制历史饮食")},text={Column{Text("目标日期：${LocalDate.ofEpochDay(targetDay)}");OutlinedTextField(source,{source=it},label={Text("来源日期 YYYY-MM-DD")},singleLine=true);Text("复制范围",Modifier.padding(top=8.dp));Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){(listOf("全天")+mealNames).forEach{v->FilterChip(meal==v,{meal=v},{Text(v)})}}}},confirmButton={TextButton({parsed?.let{onCopy(it,meal.takeUnless{m->m=="全天"})}},enabled=parsed!=null&&parsed!=targetDay){Text("下一步")}},dismissButton={TextButton(onClose){Text("取消")}})}

@Composable private fun MealCategoryManager(repo:FitLogRepository,onClose:()->Unit){
    val scope=rememberCoroutineScope()
    var rows by remember{mutableStateOf<List<LookupOptionEntity>>(emptyList())}
    var editing by remember{mutableStateOf<LookupOptionEntity?>(null)}
    var refresh by remember{mutableIntStateOf(0)}
    var error by remember{mutableStateOf("")}
    LaunchedEffect(refresh){rows=withContext(Dispatchers.IO){repo.dao.lookupOptionsOnce(LookupTypes.MEAL)}}
    fun change(block:suspend ()->Unit){
        scope.launch{
            runCatching{withContext(Dispatchers.IO){block()}}
                .onFailure{error=it.message?:"保存失败"}
            refresh++
        }
    }
    AlertDialog(
        onDismissRequest=onClose,
        title={Text("管理餐次")},
        text={Column{
            FilledTonalButton({editing=LookupOptionEntity(type=LookupTypes.MEAL,name="",orderIndex=(rows.maxOfOrNull{it.orderIndex}?:-1)+1)},Modifier.fillMaxWidth()){
                Icon(Icons.Default.Add,null);Text("新增餐次")
            }
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.heightIn(max=460.dp)){
                items(rows,key={it.id}){option->
                    ListItem(
                        headlineContent={Text(option.name,maxLines=2)},
                        supportingContent={Text(if(option.deleted)"已停用（历史记录仍保留）" else "使用中")},
                        modifier=Modifier.clickable{editing=option},
                        trailingContent={IconButton({change{repo.dao.updateLookupOption(option.copy(deleted=!option.deleted))}}){Icon(if(option.deleted)Icons.Default.Restore else Icons.Default.Delete,if(option.deleted)"恢复餐次" else "停用餐次")}}
                    )
                }
            }
        }},
        confirmButton={TextButton(onClose){Text("完成")}}
    )
    editing?.let{option->
        var name by remember(option.id){mutableStateOf(option.name)}
        AlertDialog(
            onDismissRequest={editing=null},
            title={Text(if(option.id==0L)"新增餐次" else "修改餐次")},
            text={OutlinedTextField(name,{name=it},label={Text("名称*")},singleLine=true)},
            confirmButton={TextButton({
                if(name.isNotBlank()){
                    change{if(option.id==0L)repo.dao.insertLookupOption(option.copy(name=name.trim()))else repo.renameMealCategory(option,name)}
                    editing=null
                }
            },enabled=name.isNotBlank()){Text("保存")}},
            dismissButton={TextButton({editing=null}){Text("取消")}}
        )
    }
}

@Composable private fun FoodManager(repo:FitLogRepository,onClose:()->Unit){
    var q by remember{mutableStateOf("")};var rows by remember{mutableStateOf<List<FoodIngredientEntity>>(emptyList())};val deleted by repo.dao.deletedFoods().collectAsStateWithLifecycle(emptyList());var showDeleted by remember{mutableStateOf(false)};var edit by remember{mutableStateOf<FoodIngredientEntity?>(null)};var menuId by remember{mutableStateOf<String?>(null)};var message by remember{mutableStateOf("")};var refresh by remember{mutableIntStateOf(0)};val scope=rememberCoroutineScope()
    fun change(block:suspend ()->Unit){scope.launch(Dispatchers.IO){block();withContext(Dispatchers.Main){refresh++}}}
    LaunchedEffect(q,showDeleted,refresh){if(!showDeleted)rows=withContext(Dispatchers.IO){repo.dao.searchFoods(q,100)}}
    AlertDialog(onDismissRequest=onClose,title={Text(if(showDeleted)"已删除食材" else "食材库")},confirmButton={TextButton(onClose){Text("完成")}},text={
        Column{
            Row{FilterChip(showDeleted,{showDeleted=!showDeleted},{Text("已删除")});Spacer(Modifier.weight(1f));Button({edit=FoodIngredientEntity(id="",name="",category="自定义",kcal100=0.0,protein100=0.0,carbs100=0.0,fat100=0.0,fiber100=0.0,source="用户录入",builtIn=false,userCreated=true)}){Text("新增")}}
            if(!showDeleted)OutlinedTextField(q,{q=it},label={Text("搜索")},modifier=Modifier.fillMaxWidth())
            if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.heightIn(max=460.dp)){items(if(showDeleted)deleted else rows,key={it.id}){f->
                ListItem(headlineContent={Text(f.name,maxLines=2,overflow=TextOverflow.Ellipsis)},supportingContent={Text("${f.category} · ${f.state} · 能量 ${UnitConversions.energyFromKcal(f.kcal100,"kJ").toInt()} kJ · 钠 ${f.sodium100?.toInt()?.let{"$it mg"}?:"暂无"}",maxLines=1,overflow=TextOverflow.Ellipsis)},trailingContent={
                    if(showDeleted)IconButton({change{repo.dao.setFoodDeleted(f.id,false)}}){Icon(Icons.Default.Restore,"恢复")}
                    else Box{IconButton({menuId=f.id}){Icon(Icons.Default.MoreVert,"食材菜单")};DropdownMenu(menuId==f.id,{menuId=null}){
                        DropdownMenuItem({Text(if(f.favorite)"取消收藏" else "收藏")},{change{repo.dao.updateFood(f.copy(favorite=!f.favorite))};menuId=null},leadingIcon={Icon(if(f.favorite)Icons.Default.Star else Icons.Default.StarBorder,null)})
                        DropdownMenuItem({Text("复制")},{scope.launch{val copied=withContext(Dispatchers.IO){repo.copyFood(f.id)};message=if(copied==null)"复制失败" else "已复制为 ${copied.name}";q=copied?.name.orEmpty();refresh++;menuId=null}},leadingIcon={Icon(Icons.Default.ContentCopy,null)})
                        if(f.userCreated)DropdownMenuItem({Text("编辑")},{edit=f;menuId=null},leadingIcon={Icon(Icons.Default.Edit,null)})
                        DropdownMenuItem({Text("删除")},{change{repo.deleteFood(f.id)};menuId=null},leadingIcon={Icon(Icons.Default.Delete,null)})
                    }}
                })
            }}
        }
    })
    edit?.let{FoodEditor(it,{edit=null}){saved->q=saved.name;change{repo.saveCustomFood(saved)};edit=null}}
}

@Composable private fun FoodEditor(initial:FoodIngredientEntity,onClose:()->Unit,onSave:(FoodIngredientEntity)->Unit){
    var name by remember{mutableStateOf(initial.name)};var category by remember{mutableStateOf(initial.category)};var state by remember{mutableStateOf(initial.state)};var energyKj by remember{mutableStateOf(UnitConversions.oneDecimal(UnitConversions.energyFromKcal(initial.kcal100,"kJ")).toString())};var protein by remember{mutableStateOf(initial.protein100.toString())};var carbs by remember{mutableStateOf(initial.carbs100.toString())};var fat by remember{mutableStateOf(initial.fat100.toString())};var fiber by remember{mutableStateOf(initial.fiber100.toString())};var sodium by remember{mutableStateOf(initial.sodium100?.toString()?:"")}
    val vals=listOf(energyKj,protein,carbs,fat,fiber).map{it.toDoubleOrNull()}
    val sodiumValue=sodium.toDoubleOrNull()
    val valid=name.isNotBlank()&&vals.all{it!=null}&&vals[0]!! in 0.0..4184.0&&vals.drop(1).all{it!! in 0.0..1000.0}&&(sodium.isBlank()||sodiumValue?.let{it in 0.0..40000.0}==true)
    AlertDialog(onDismissRequest=onClose,title={Text(if(initial.id.isBlank())"新增食材" else "编辑食材")},text={LazyColumn{item{OutlinedTextField(name,{name=it},label={Text("名称*")});OutlinedTextField(category,{category=it},label={Text("分类")});Row{FilterChip(state=="生",{state="生"},{Text("生")});FilterChip(state=="熟",{state="熟"},{Text("熟")})};NutrientField(energyKj,{energyKj=it},"能量 kJ/100g");Text("按食品包装填写 kJ，保存后自动换算用于应用内计算。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant);NutrientField(protein,{protein=it},"蛋白质 g/100g");NutrientField(carbs,{carbs=it},"碳水 g/100g");NutrientField(fat,{fat=it},"脂肪 g/100g");NutrientField(fiber,{fiber=it},"纤维 g/100g");NutrientField(sodium,{sodium=it},"钠 mg/100g（可选）")}}},confirmButton={TextButton(onClick={onSave(initial.copy(name=name,category=category,state=state,kcal100=UnitConversions.energyToKcal(vals[0]!!,"kJ"),protein100=vals[1]!!,carbs100=vals[2]!!,fat100=vals[3]!!,fiber100=vals[4]!!,sodium100=sodiumValue,source="用户录入",estimated=false))},enabled=valid){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
}
@Composable private fun NutrientField(value:String,set:(String)->Unit,label:String){OutlinedTextField(value,{set(it.filter{c->c.isDigit()||c=='.'})},label={Text(label)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())}

@Composable private fun MealTemplateManager(repo:FitLogRepository,undoHistory:NutritionUndoHistory,onRestoreDefaults:()->Unit,onClose:()->Unit,onApply:(Long)->Unit){
    val templates by repo.dao.mealTemplates().collectAsStateWithLifecycle(emptyList());val scope=rememberCoroutineScope();var edit by remember{mutableStateOf<MealTemplateEntity?>(null)}
    AlertDialog(onDismissRequest=onClose,title={Row(verticalAlignment=Alignment.CenterVertically){Text("饮食模板",Modifier.weight(1f));NutritionUndoActions(undoHistory,scope)}},confirmButton={TextButton(onClose){Text("关闭")}},text={
        LazyColumn(Modifier.heightIn(max=460.dp)){item{TextButton(onRestoreDefaults){Icon(Icons.Default.Restore,null);Text("恢复默认模板")}};if(templates.isEmpty())item{Box(Modifier.fillMaxWidth().height(120.dp),contentAlignment=Alignment.Center){Text("先从某天饮食保存模板")}} else items(templates,key={it.id}){t->ListItem(headlineContent={Text(t.name)},modifier=Modifier.clickable{onApply(t.id)},trailingContent={Row{IconButton({edit=t}){Icon(Icons.Default.Edit,"编辑")};IconButton({scope.launch(Dispatchers.IO){repo.duplicateMealTemplate(t.id)}}){Icon(Icons.Default.ContentCopy,"复制")};IconButton({scope.launch{repo.dao.setMealTemplateDeleted(t.id,true);undoHistory.record(NutritionUndoEntry({repo.dao.setMealTemplateDeleted(t.id,false)},{repo.dao.setMealTemplateDeleted(t.id,true)}))}}){Icon(Icons.Default.Delete,"删除")}}})}}
    })
    edit?.let{MealTemplateContentEditor(it,repo){edit=null}}
}

@Composable private fun MealTemplateContentEditor(initial:MealTemplateEntity,repo:FitLogRepository,onClose:()->Unit){
    val scope=rememberCoroutineScope();var name by remember(initial.id){mutableStateOf(initial.name)};var notes by remember(initial.id){mutableStateOf(initial.notes)};var rows by remember{mutableStateOf<List<MealTemplateItemEntity>>(emptyList())};var refresh by remember{mutableIntStateOf(0)};var editItem by remember{mutableStateOf<MealTemplateItemEntity?>(null)};var add by remember{mutableStateOf(false)}
    fun change(block:suspend ()->Unit){scope.launch{withContext(Dispatchers.IO){block()};refresh++}}
    LaunchedEffect(initial.id,refresh){rows=withContext(Dispatchers.IO){repo.dao.mealTemplateItems(initial.id)}}
    AlertDialog(onDismissRequest=onClose,title={Text("编辑饮食模板")},text={LazyColumn(Modifier.heightIn(max=520.dp)){item{OutlinedTextField(name,{name=it},label={Text("模板名称*")},modifier=Modifier.fillMaxWidth());OutlinedTextField(notes,{notes=it},label={Text("模板备注")},modifier=Modifier.fillMaxWidth());Button({add=true},Modifier.fillMaxWidth().padding(vertical=8.dp)){Icon(Icons.Default.Add,null);Text("添加食材")}};items(rows,key={it.id}){item->ListItem(headlineContent={Text(item.foodNameSnapshot)},supportingContent={Text("${item.meal} · ${item.grams}g · ${item.stateSnapshot}")},modifier=Modifier.clickable{editItem=item},trailingContent={Row{IconButton({change{repo.moveMealTemplateItem(item,-1)}}){Icon(Icons.Default.ArrowUpward,"上移")};IconButton({change{repo.moveMealTemplateItem(item,1)}}){Icon(Icons.Default.ArrowDownward,"下移")};IconButton({change{repo.dao.deleteMealTemplateItem(item)}}){Icon(Icons.Default.Delete,"删除食材")}}})}}},confirmButton={TextButton({if(name.isNotBlank())change{repo.dao.updateMealTemplate(initial.copy(name=name.trim(),notes=notes.trim()))};onClose()},enabled=name.isNotBlank()){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
    if(add)MealTemplateFoodPicker(repo,onClose={add=false}){food->change{repo.addFoodToMealTemplate(initial.id,food.id)};add=false}
    editItem?.let{item->MealTemplateItemDialog(item,onClose={editItem=null}){updated->change{repo.dao.updateMealTemplateItem(updated)};editItem=null}}
}

@Composable private fun MealTemplateFoodPicker(repo:FitLogRepository,onClose:()->Unit,onPick:(FoodIngredientEntity)->Unit){
    var q by remember{mutableStateOf("")};var rows by remember{mutableStateOf<List<FoodIngredientEntity>>(emptyList())};LaunchedEffect(q){rows=withContext(Dispatchers.IO){repo.dao.searchFoods(q,50)}};AlertDialog(onDismissRequest=onClose,title={Text("添加模板食材")},text={Column{OutlinedTextField(q,{q=it},label={Text("名称、别名或拼音")},leadingIcon={Icon(Icons.Default.Search,null)},modifier=Modifier.fillMaxWidth());LazyColumn(Modifier.heightIn(max=360.dp)){items(rows,key={it.id}){food->ListItem(headlineContent={Text(food.name)},supportingContent={Text("${food.state} · 默认 ${food.defaultGrams}g")},modifier=Modifier.clickable{onPick(food)})}}}},confirmButton={},dismissButton={TextButton(onClose){Text("取消")}})
}

@Composable private fun MealTemplateItemDialog(initial:MealTemplateItemEntity,onClose:()->Unit,onSave:(MealTemplateItemEntity)->Unit){
    var meal by remember{mutableStateOf(initial.meal)};var grams by remember{mutableStateOf(initial.grams.toString())}
    AlertDialog(onDismissRequest=onClose,title={Text(initial.foodNameSnapshot)},text={Column{Text("餐次");Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){meals.forEach{value->FilterChip(meal==value,{meal=value},{Text(value)})}};OutlinedTextField(grams,{grams=it.filter{c->c.isDigit()||c=='.'}},label={Text("默认重量 g")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())}},confirmButton={TextButton({grams.toDoubleOrNull()?.takeIf{it in 0.1..100000.0}?.let{onSave(initial.copy(meal=meal,grams=it))}},enabled=grams.toDoubleOrNull()?.let{it in 0.1..100000.0}==true){Text("保存")}},dismissButton={TextButton(onClose){Text("取消")}})
}
