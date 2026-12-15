package com.fitlog.offline.feature.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.data.NutritionTotal
import com.fitlog.offline.domain.*
import com.fitlog.offline.settings.*
import com.fitlog.offline.ui.*
import kotlinx.coroutines.*
import java.time.LocalDate

@Composable fun DashboardFeature(app:FitLogApplication,onTraining:()->Unit,onFood:()->Unit,onBody:()->Unit,onSettings:()->Unit){
    val dao=app.database.dao()
    val config by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings())
    val today=todayEpoch()
    val n by remember(today){dao.nutritionTotal(today)}.collectAsStateWithLifecycle(NutritionTotal(0.0,0.0,0.0,0.0,0.0))
    val bodies by remember(today){dao.bodyRecordsRange(today-6,today)}.collectAsStateWithLifecycle(emptyList())
    val latest by remember(today){dao.weightAt(today)}.collectAsStateWithLifecycle(null)
    val recovery by remember(today){dao.recoveries(today-6,today)}.collectAsStateWithLifecycle(emptyList())
    val training by remember(today){dao.dayWorkouts(today)}.collectAsStateWithLifecycle(emptyList())
    val active by remember{dao.currentWorkout()}.collectAsStateWithLifecycle(null)
    val weeks by remember(today){dao.dailyVolumes(today-6,today)}.collectAsStateWithLifecycle(emptyList())
    val nutrition by remember(today){dao.nutritionSummaries(today-6,today)}.collectAsStateWithLifecycle(emptyList())
    val link by remember{dao.watchLink()}.collectAsStateWithLifecycle(null)
    val pending by remember{dao.pendingVersions()}.collectAsStateWithLifecycle(0)
    val scope=rememberCoroutineScope()
    val snack=remember{SnackbarHostState()}
    var date by remember{mutableStateOf(false)}
    val current=active
    val moves by remember(current?.id){dao.workoutExercises(current?.id?:-1)}.collectAsStateWithLifecycle(emptyList())
    val sets by remember(moves){dao.setsForExercises(moves.map{it.id})}.collectAsStateWithLifecycle(emptyList())
    val groups=sets.filter{config.showWarmup||it.setType!="热身组"}.groupBy{s->
        val m=moves.firstOrNull{it.id==s.workoutExerciseId}
        (m?.supersetGroupId?:s.workoutExerciseId.toString()) to s.setIndex
    }
    fun copy(day:Long){scope.launch{
        try{
            app.writeStore.flushAll()
            val text=app.database.withTransaction{dao.report(day,true).summary(config)}
            copyReport(app,if(day==today)text else text.replace("今日","当日"))
            snack.showSnackbar("摘要已复制")
        }catch(e:CancellationException){throw e}catch(_:Exception){snack.showSnackbar("复制失败，请检查未保存的操作")}
    }}
    if(date)DateSelection(today,{date=false}){date=false;copy(it)}
    fun weight(value:Double)=decimal(UnitConversions.weightFromKg(value,config.weightUnit))+" "+config.weightUnit
    fun remaining(v:Double)=if(v>=0)"剩余 ${v.toInt()}"else "超出 ${(-v).toInt()}"
    Scaffold(snackbarHost={SnackbarHost(snack)},contentWindowInsets=WindowInsets(0,0,0,0)){pad->
        LazyColumn(Modifier.fillMaxSize().padding(pad),verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=24.dp)){
            item{PageHeader("今天",LocalDate.ofEpochDay(today).toString()){
                IconButton({date=true}){Icon(Icons.Default.CalendarMonth,"复制指定日期摘要")}
                IconButton({copy(today)}){Icon(Icons.Default.ContentCopy,"复制今日摘要")}
                IconButton(onSettings){Icon(Icons.Default.Settings,"设置")}
            }}
            if(link?.enabled==true&&(pending>0||!link?.problem.isNullOrEmpty()))item{
                TextButton(onSettings,Modifier.padding(horizontal=12.dp)){Text(link?.problem?.takeIf{it.isNotEmpty()}?:"Google Sheets · 待同步 $pending 条")}
            }
            item{HomeCard("训练",onTraining){
                if(current!=null){
                    var minute by remember(current.id){mutableLongStateOf(0L)}
                    LaunchedEffect(current.id,current.completed){
                        while(!current.completed){
                            minute=((System.currentTimeMillis()-current.startedAt)/60000).coerceAtLeast(0)
                            delay(15000)
                        }
                    }
                    Text(current.name,style=MaterialTheme.typography.headlineMedium)
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("${groups.values.count{g->g.all{it.completed}}}/${groups.size} 组 · ${if(current.completed)current.durationSeconds/60 else minute} 分钟",Modifier.weight(1f))
                        Button(onTraining){Text(if(current.completed)"继续修改" else "继续训练")}
                    }
                }else{
                    Text(if(training.isEmpty())"尚未训练"else "已完成 ${training.size} 次",style=MaterialTheme.typography.headlineMedium)
                    Text(if(training.isEmpty())"进入训练工作台"else "${training.sumOf{it.durationSeconds}/60} 分钟 · ${training.joinToString{it.bodyParts}}")
                }
            }}
            item{HomeCard("饮食",onFood){
                Text("${remaining(UnitConversions.energyFromKcal(config.calorieGoal-n.kcal,config.energyUnit))} ${config.energyUnit}",style=MaterialTheme.typography.headlineMedium)
                Text(if(config.proteinGoal>0)"蛋白质 ${remaining(config.proteinGoal-n.protein)} g" else "蛋白质 ${decimal(n.protein)} g",style=MaterialTheme.typography.titleMedium)
                Meter(UnitConversions.energyFromKcal(n.kcal,config.energyUnit),UnitConversions.energyFromKcal(config.calorieGoal.toDouble(),config.energyUnit),config.energyUnit)
                if(config.proteinGoal>0)Meter(n.protein,config.proteinGoal.toDouble(),"g")
            }}
            item{HomeCard("身体",onBody){
                Text(latest?.let{weight(it.weightKg)}?:"暂无体重",style=MaterialTheme.typography.headlineMedium)
                val avg=if(bodies.isEmpty())"—" else weight(bodies.map{it.weightKg}.average())
                val sleep=recovery.lastOrNull{it.sleepHours!=null}?.sleepHours?.let{"${decimal(it)} h"}?:"—"
                Text("7 日均值 $avg · 最近睡眠 $sleep")
                if(bodies.size>1)Text("7 日变化 ${weight(bodies.last().weightKg-bodies.first().weightKg)}",style=MaterialTheme.typography.bodySmall)
            }}
            item{Column(Modifier.padding(horizontal=20.dp)){
                Text("最近 7 天",style=MaterialTheme.typography.titleMedium)
                Text("训练量 ${weight(weeks.sumOf{it.volumeKg})} · 有效组 ${weeks.sumOf{it.effectiveSets}}")
                if(nutrition.isNotEmpty()&&config.proteinGoal>0)Text("蛋白质达标 ${nutrition.count{it.protein>=config.proteinGoal}} / ${nutrition.size} 个记录日")
            }}
        }
    }
}
@Composable private fun Meter(v:Double,total:Double,unit:String){
    val ratio=(v/total.coerceAtLeast(1.0)).toFloat()
    Row{Text("${v.toInt()} / ${total.toInt()} $unit",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall);Text("${(ratio*100).toInt()}%",style=MaterialTheme.typography.bodySmall)}
    LinearProgressIndicator(progress={ratio.coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
}
@Composable private fun HomeCard(title:String,go:()->Unit,content:@Composable ColumnScope.()->Unit){
    Card(go,Modifier.fillMaxWidth().padding(horizontal=14.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
        Column(Modifier.padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Icon(when(title){"训练"->Icons.Default.FitnessCenter;"饮食"->Icons.Default.Restaurant;else->Icons.Default.MonitorWeight},null)
                Text(title,Modifier.weight(1f).padding(start=8.dp),style=MaterialTheme.typography.titleMedium)
                Icon(Icons.Default.ChevronRight,null)
            }
            content()
        }
    }
}
