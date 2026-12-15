package com.fitlog.offline.feature.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.room.withTransaction
import com.fitlog.offline.ui.*
import com.fitlog.offline.domain.report
import com.fitlog.offline.domain.decimal
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.data.LookupTypes
import com.fitlog.offline.data.WorkoutPartPerformance
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun AnalyticsFeature(app:FitLogApplication,onSettings:()->Unit){
    var days by remember{mutableIntStateOf(30)}
    val settings by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings())
    val today=todayEpoch()
    var tab by remember{mutableIntStateOf(0)}
    var bounds by remember{mutableStateOf<LongRange?>(null)}
    var picking by remember{mutableIntStateOf(0)}
    var first by remember{mutableLongStateOf(today)}
    var detail by remember{mutableStateOf<Long?>(null)}
    val to=bounds?.last?:today
    val from=bounds?.first?:(to-days+1)
    if(picking!=0)key(picking){DateSelection(if(picking==1)from else to,{picking=0},if(picking==1)"开始日期" else "结束日期"){day->
        if(picking==1){first=day;picking=2}else{bounds=minOf(day,first)..maxOf(day,first);picking=0}
    }}
    detail?.let{day->
        var summary by remember(day,settings){mutableStateOf("读取中…")}
        LaunchedEffect(day,settings){
            summary=app.database.withTransaction{app.database.dao().report(day).summary(settings)}
        }
        AlertDialog(onDismissRequest={detail=null},title={Text(LocalDate.ofEpochDay(day).toString())},
            text={Text(summary,Modifier.verticalScroll(rememberScrollState()))},confirmButton={TextButton({detail=null}){Text("关闭")}})
    }
    val dao=app.database.dao()
    val volumes by remember(from,to){dao.dailyVolumes(from,to)}.collectAsStateWithLifecycle(emptyList())
    val body by remember(from,to){dao.bodyRecordsRange(from,to)}.collectAsStateWithLifecycle(emptyList())
    val nutrition by remember(from,to){dao.nutritionSummaries(from,to)}.collectAsStateWithLifecycle(emptyList())
    val muscles by remember(from,to){dao.muscleTotals(from,to)}.collectAsStateWithLifecycle(emptyList())
    val oneRm by remember(from,to){dao.bestOneRm(from,to)}.collectAsStateWithLifecycle(emptyList())
    val partOptions by dao.lookupOptions(LookupTypes.TRAINING_PART).collectAsStateWithLifecycle(emptyList())
    var selectedPart by remember{mutableStateOf("")}
    LaunchedEffect(partOptions){if(selectedPart.isBlank())selectedPart=partOptions.firstOrNull()?.name.orEmpty()}
    var count by remember{mutableIntStateOf(5)}
    var custom by remember{mutableStateOf(false)}
    var customText by remember{mutableStateOf("12")}
    val compareCount=if(custom)customText.toIntOrNull()?.coerceIn(2,100)?:5 else count
    val performances by remember(selectedPart,compareCount){dao.recentWorkoutPerformancesForPart(selectedPart,compareCount)}.collectAsStateWithLifecycle(emptyList())
    val compared=performances.reversed()
    val rest by remember(from,to){dao.recoveries(from,to)}.collectAsStateWithLifecycle(emptyList())
    Column(Modifier.fillMaxSize()){
        PageHeader("分析"){IconButton(onSettings){Icon(Icons.Default.Settings,"设置")}}
        TabRow(tab){
            listOf("训练","饮食","身体与恢复").forEachIndexed{i,label->Tab(tab==i,{tab=i},text={Text(label)})}
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            listOf(7,14,30,90).forEach{d->FilterChip(bounds==null&&days==d,{days=d;bounds=null},{Text("$d 天")})}
            FilterChip(bounds!=null,{picking=1},{Text("自定义日期")})
        }
        if(bounds!=null)Text("${LocalDate.ofEpochDay(from)} 至 ${LocalDate.ofEpochDay(to)}",Modifier.padding(horizontal=16.dp))
        key(tab,from,to){LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=28.dp)){
            fun chart(title:String,points:List<Pair<Long,Double>>,unit:String){
                item(title){TrendCard(title,points,unit,from,to){detail=it}}
            }
            fun insight(label:String,body:String){item(label){
                Card(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp)){
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Text(label,style=MaterialTheme.typography.titleMedium)
                        Text(body,style=MaterialTheme.typography.bodyMedium)
                    }
                }
            }}
            when(tab){
                0->{
                    val volume=decimal(UnitConversions.weightFromKg(volumes.sumOf{it.volumeKg},settings.weightUnit))
                    insight("周期总览","${volumes.size} 天训练 · ${volumes.sumOf{it.effectiveSets}} 有效组 · $volume ${settings.weightUnit}")
                    chart("训练量",volumes.map{it.dateEpochDay to UnitConversions.weightFromKg(it.volumeKg,settings.weightUnit)},settings.weightUnit)
                    val weekly=volumes.groupBy{it.dateEpochDay-LocalDate.ofEpochDay(it.dateEpochDay).dayOfWeek.value+1}
                    if(weekly.isNotEmpty())insight("按周汇总 · 周一起算",weekly.entries.toList().takeLast(12).joinToString("\n"){(day,list)->
                        "${LocalDate.ofEpochDay(day)}  ·  ${list.sumOf{it.effectiveSets}} 组  ·  ${decimal(UnitConversions.weightFromKg(list.sumOf{it.volumeKg},settings.weightUnit))} ${settings.weightUnit}"
                    })
        item{Text("肌群有效组",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(horizontal=16.dp,vertical=12.dp))}
        items(muscles,key={it.muscle}){m->ListItem(headlineContent={Text(m.muscle)},supportingContent={Text("训练量 ${UnitConversions.weightFromKg(m.volumeKg,settings.weightUnit).toInt()} ${settings.weightUnit}")},trailingContent={Text("${m.effectiveSets} 组",color=MaterialTheme.colorScheme.primary)})}
        item{Text("动作估算 1RM",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(horizontal=16.dp,vertical=12.dp));Text("采用多公式综合估算；超过 15 次不计算。",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(horizontal=16.dp))}
        items(oneRm,key={it.name}){x->ListItem(headlineContent={Text(x.name,maxLines=2)},trailingContent={Text("${"%.1f".format(UnitConversions.weightFromKg(x.estimatedOneRm,settings.weightUnit))} ${settings.weightUnit}")})}
        item{
            Text("同部位训练对比",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                partOptions.forEach{option->FilterChip(selectedPart==option.name,{selectedPart=option.name},{Text(option.name)})}
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=0.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf(5,10,20).forEach{value->FilterChip(!custom&&count==value,{custom=false;count=value},{Text("最近 $value 次")})}
                FilterChip(custom,{custom=true},{Text("自定义")})
            }
            if(custom)OutlinedTextField(customText,{customText=it.filter(Char::isDigit)},label={Text("对比次数 2–100")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp))
            PartComparisonCard(selectedPart,compared,settings.weightUnit)
        }
                }
                1->{
                    val countDays=nutrition.size
                    fun pct(n:Int)=if(countDays==0)"—"else "${100*n/countDays}%"
                    val energy=pct(nutrition.count{it.kcal in settings.calorieGoal*.9..settings.calorieGoal*1.1})
                    val protein=if(settings.proteinGoal==0)"未设目标"else pct(nutrition.count{it.protein>=settings.proteinGoal})
                    insight("饮食 · $countDays 天有记录","能量在目标 ±10% 内 $energy · 蛋白达标 $protein\n仅统计有记录日，使用当前目标。钠缺失 ${nutrition.count{it.sodium==null}} 天。")
                    chart("每日能量",nutrition.map{it.dateEpochDay to UnitConversions.energyFromKcal(it.kcal,settings.energyUnit)},settings.energyUnit)
                    chart("蛋白质",nutrition.map{it.dateEpochDay to it.protein},"g")
                    chart("碳水",nutrition.map{it.dateEpochDay to it.carbs},"g")
                    chart("脂肪",nutrition.map{it.dateEpochDay to it.fat},"g")
                    chart("膳食纤维",nutrition.map{it.dateEpochDay to it.fiber},"g")
                    chart("钠",nutrition.mapNotNull{n->n.sodium?.let{n.dateEpochDay to it}},"mg")
                }
                else->{
                    val avg=rest.mapNotNull{it.sleepHours}.average().takeIf{it.isFinite()}?.let{decimal(it)+" 小时"}?:"—"
                    insight("恢复 · ${rest.size} 天有记录","平均睡眠 $avg · ${body.size} 天有测量")
                    chart("体重",body.map{it.dateEpochDay to UnitConversions.weightFromKg(it.weightKg,settings.weightUnit)},settings.weightUnit)
                    chart("体脂率",body.mapNotNull{r->r.bodyFatPercent?.let{r.dateEpochDay to it}},"%")
                    chart("腰围",body.mapNotNull{r->r.waistCm?.let{r.dateEpochDay to UnitConversions.lengthFromCm(it,settings.lengthUnit)}},settings.lengthUnit)
                    chart("骨骼肌",body.mapNotNull{r->r.skeletalMuscleKg?.let{r.dateEpochDay to UnitConversions.weightFromKg(it,settings.weightUnit)}},settings.weightUnit)
                    chart("睡眠时长",rest.mapNotNull{r->r.sleepHours?.let{r.dateEpochDay to it}},"小时")
                    chart("静息心率",rest.mapNotNull{r->r.restingHeartRate?.let{r.dateEpochDay to it.toDouble()}},"bpm")
                    chart("睡眠质量",rest.mapNotNull{r->r.sleepQuality?.let{r.dateEpochDay to it.toDouble()}},"分")
                    chart("疲劳",rest.mapNotNull{r->r.fatigue?.let{r.dateEpochDay to it.toDouble()}},"分")
                    chart("酸痛",rest.mapNotNull{r->r.soreness?.let{r.dateEpochDay to it.toDouble()}},"分")
                    chart("压力",rest.mapNotNull{r->r.stress?.let{r.dateEpochDay to it.toDouble()}},"分")
                }
            }
        }}
    }
}

@Composable
private fun PartComparisonCard(part:String,rows:List<WorkoutPartPerformance>,weightUnit:String){
    Card(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp)){
        Column(Modifier.padding(12.dp)){
            Text(if(part.isBlank())"请选择训练部位" else "$part · ${rows.size} 次记录",style=MaterialTheme.typography.titleMedium)
            if(rows.isEmpty())Text("暂无同部位已完成训练",Modifier.padding(vertical=12.dp))
            else {
                val first=rows.first()
                val last=rows.last()
                val volumeValues=rows.map{UnitConversions.weightFromKg(it.volumeKg,weightUnit)}
                val change=if(first.volumeKg>0)(last.volumeKg-first.volumeKg)/first.volumeKg*100 else null
                Text("最近：${LocalDate.ofEpochDay(last.dateEpochDay)} · ${last.workingSets} 组 · ${last.totalReps} 次",style=MaterialTheme.typography.bodyMedium)
                Text("训练量 ${UnitConversions.weightFromKg(last.volumeKg,weightUnit).toInt()} $weightUnit${change?.let{" · 较首条 ${if(it>=0)"+" else ""}${"%.1f".format(it)}%"}?:""}",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                MiniLine(volumeValues,"$part 最近训练量")
                rows.takeLast(5).reversed().forEach{row->
                    Text("${LocalDate.ofEpochDay(row.dateEpochDay)}  ${row.name}  ${row.workingSets}组/${row.totalReps}次 · ${"%.1f".format(UnitConversions.weightFromKg(row.volumeKg,weightUnit))} $weightUnit",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=4.dp))
                }
            }
        }
    }
}

@Composable
private fun TrendCard(title:String,points:List<Pair<Long,Double>>,unit:String,from:Long,to:Long,onDay:(Long)->Unit){
    var details by remember{mutableStateOf(false)}
    Card(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp)){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(title,style=MaterialTheme.typography.titleMedium)
        if(points.isEmpty())Text("暂无数据",Modifier.padding(vertical=12.dp))else{
            Text("最新 ${"%.1f".format(points.last().second)} $unit",style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary)
            Text("${LocalDate.ofEpochDay(points.last().first)} · ${points.size} 天有记录",style=MaterialTheme.typography.labelMedium)
            val color=MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxWidth().height(120.dp).semantics{contentDescription="$title，按自然日期绘制，缺失日留空，共 ${points.size} 个点"}){
                val low=points.minOf{it.second};val range=(points.maxOf{it.second}-low).takeIf{it>0}?:1.0
                fun at(p:Pair<Long,Double>)=Offset(((p.first-from).toDouble()/(to-from).coerceAtLeast(1)*size.width).toFloat(),size.height-8-((p.second-low)/range*(size.height-16)).toFloat())
                points.zipWithNext().filter{(a,b)->b.first-a.first==1L}.forEach{(a,b)->drawLine(color,at(a),at(b),4f)}
                points.forEach{drawCircle(color,5f,at(it))}
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(LocalDate.ofEpochDay(from).toString(),style=MaterialTheme.typography.labelSmall);Text(LocalDate.ofEpochDay(to).toString(),style=MaterialTheme.typography.labelSmall)}
            Text("纵轴 ${"%.1f".format(points.minOf{it.second})}–${"%.1f".format(points.maxOf{it.second})} $unit",style=MaterialTheme.typography.labelSmall)
            TextButton({details=!details}){Text(if(details)"收起逐日数值" else "查看逐日数值")}
            if(details)points.forEach{(day,value)->Row(Modifier.fillMaxWidth().clickable{onDay(day)}.padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceBetween){Text(LocalDate.ofEpochDay(day).toString(),style=MaterialTheme.typography.bodySmall);Text("${"%.2f".format(value)} $unit",style=MaterialTheme.typography.bodySmall)}}
            Text("横轴按自然日；未记录日期留空",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }}
}

@Composable
private fun MiniLine(values:List<Double>,label:String){
    val color=MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(120.dp).padding(top=8.dp).semantics{contentDescription="$label 趋势，共 ${values.size} 个数据点"}){
        if(values.size==1){drawCircle(color,6f,Offset(size.width/2,size.height/2));return@Canvas}
        val min=values.min()
        val max=values.max()
        val range=(max-min).takeIf{it>0}?:1.0
        val pts=values.mapIndexed{i,v->Offset(i*size.width/(values.size-1),size.height-((v-min)/range*size.height).toFloat())}
        pts.zipWithNext().forEach{(a,b)->drawLine(color,a,b,4f)}
        pts.forEach{drawCircle(color,5f,it)}
    }
}
