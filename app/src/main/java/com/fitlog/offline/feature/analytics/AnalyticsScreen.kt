package com.fitlog.offline.feature.analytics

import androidx.compose.foundation.Canvas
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

private fun WorkoutPartPerformance.matchesPart(part:String):Boolean{
    val aliases=when(part){
        "胸部"->listOf("胸部","胸")
        "肩部"->listOf("肩部","肩")
        "背部"->listOf("背部","背")
        "腿部"->listOf("腿部","腿","股四头","臀腿","腘绳","臀")
        "手臂"->listOf("手臂","二头","三头","肱二头","肱三头")
        else->listOf(part)
    }
    return aliases.any{bodyParts.contains(it)}
}

@Composable
fun AnalyticsFeature(app:FitLogApplication,onSettings:()->Unit){
    var days by remember{mutableIntStateOf(30)}
    val settings by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings())
    val to=LocalDate.now().toEpochDay()
    val from=to-days+1
    val dao=app.database.dao()
    val volumes by dao.dailyVolumes(from,to).collectAsStateWithLifecycle(emptyList())
    val body by dao.bodyRecordsRange(from,to).collectAsStateWithLifecycle(emptyList())
    val nutrition by dao.nutritionSummaries(from,to).collectAsStateWithLifecycle(emptyList())
    val muscles by dao.muscleTotals(from,to).collectAsStateWithLifecycle(emptyList())
    val oneRm by dao.bestOneRm(from,to).collectAsStateWithLifecycle(emptyList())
    val performances by dao.recentWorkoutPerformances(200).collectAsStateWithLifecycle(emptyList())
    val partOptions by dao.lookupOptions(LookupTypes.TRAINING_PART).collectAsStateWithLifecycle(emptyList())
    var selectedPart by remember{mutableStateOf("")}
    LaunchedEffect(partOptions){if(selectedPart.isBlank())selectedPart=partOptions.firstOrNull()?.name.orEmpty()}
    var count by remember{mutableIntStateOf(5)}
    var custom by remember{mutableStateOf(false)}
    var customText by remember{mutableStateOf("12")}
    val compareCount=if(custom)customText.toIntOrNull()?.coerceIn(2,100)?:5 else count
    val compared=performances.filter{it.matchesPart(selectedPart)}.take(compareCount).reversed()
    val tips=buildList{
        if(body.size>=2){val d=body.last().weightKg-body.first().weightKg;if(abs(d)>body.first().weightKg*.02)add("体重在所选周期变化超过 2%，建议检查能量目标与记录一致性。")}
        if(muscles.isNotEmpty()&&muscles.first().effectiveSets>25)add("${muscles.first().muscle}有效组较高，留意恢复与关节反馈。")
        if(volumes.isEmpty())add("记录至少一次完成训练后，这里会显示训练趋势。")
    }

    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=28.dp)){
        item{
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp)){
                Text("分析",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.weight(1f))
                IconButton(onSettings){Icon(Icons.Default.Settings,"设置")}
            }
        }
        item{
            Text("同部位训练对比",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                partOptions.forEach{option->FilterChip(selectedPart==option.name,{selectedPart=option.name},{Text(option.name)})}
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf(5,10,20).forEach{value->FilterChip(!custom&&count==value,{custom=false;count=value},{Text("最近 $value 次")})}
                FilterChip(custom,{custom=true},{Text("自定义")})
            }
            if(custom)OutlinedTextField(customText,{customText=it.filter(Char::isDigit)},label={Text("对比次数 2–100")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp))
            PartComparisonCard(selectedPart,compared,settings.weightUnit)
        }
        item{
            Text("周期趋势",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(7,14,30,90).forEach{d->FilterChip(days==d,{days=d},{Text("$d 天")})}}
        }
        item{TrendCard("训练量",volumes.map{UnitConversions.weightFromKg(it.volumeKg,settings.weightUnit)},settings.weightUnit)}
        item{TrendCard("体重",body.map{UnitConversions.weightFromKg(it.weightKg,settings.weightUnit)},settings.weightUnit)}
        item{TrendCard("每日能量",nutrition.map{UnitConversions.energyFromKcal(it.kcal,settings.energyUnit)},settings.energyUnit)}
        item{Text("肌群有效组",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(16.dp))}
        items(muscles,key={it.muscle}){m->ListItem(headlineContent={Text(m.muscle)},supportingContent={Text("训练量 ${UnitConversions.weightFromKg(m.volumeKg,settings.weightUnit).toInt()} ${settings.weightUnit}")},trailingContent={Text("${m.effectiveSets} 组",color=MaterialTheme.colorScheme.primary)})}
        item{Text("动作估算 1RM",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(16.dp));Text("采用多公式综合估算；超过 15 次不计算。",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(horizontal=16.dp))}
        items(oneRm,key={it.name}){x->ListItem(headlineContent={Text(x.name,maxLines=2)},trailingContent={Text("${"%.1f".format(UnitConversions.weightFromKg(x.estimatedOneRm,settings.weightUnit))} ${settings.weightUnit}")})}
        item{Card(Modifier.fillMaxWidth().padding(12.dp)){Column(Modifier.padding(16.dp)){Text("本地规则提示",style=MaterialTheme.typography.titleMedium);if(tips.isEmpty())Text("当前记录未发现明显异常。")else tips.forEach{Text("• $it",Modifier.padding(top=6.dp))};Text("仅基于本机数据，不调用在线 AI。",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=8.dp))}}}
    }
}

@Composable
private fun PartComparisonCard(part:String,rows:List<WorkoutPartPerformance>,weightUnit:String){
    Card(Modifier.fillMaxWidth().padding(12.dp)){
        Column(Modifier.padding(16.dp)){
            Text(if(part.isBlank())"请选择训练部位" else "$part · ${rows.size} 次记录",style=MaterialTheme.typography.titleMedium)
            if(rows.isEmpty())Text("暂无同部位已完成训练",Modifier.padding(vertical=24.dp))
            else {
                val first=rows.first()
                val last=rows.last()
                val volumeValues=rows.map{UnitConversions.weightFromKg(it.volumeKg,weightUnit)}
                val change=if(first.volumeKg>0)(last.volumeKg-first.volumeKg)/first.volumeKg*100 else null
                Text("最近：${LocalDate.ofEpochDay(last.dateEpochDay)} · ${last.workingSets} 组 · ${last.totalReps} 次",style=MaterialTheme.typography.bodyMedium)
                Text("训练量 ${UnitConversions.weightFromKg(last.volumeKg,weightUnit).toInt()} $weightUnit${change?.let{" · 较首条 ${if(it>=0)"+" else ""}${"%.1f".format(it)}%"}?:""}",style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                MiniLine(volumeValues,"$part 最近训练量")
                rows.takeLast(5).reversed().forEach{row->
                    Text("${LocalDate.ofEpochDay(row.dateEpochDay)}  ${row.name}  ${row.workingSets}组/${row.totalReps}次",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=4.dp))
                }
            }
        }
    }
}

@Composable
private fun TrendCard(title:String,values:List<Double>,unit:String){
    Card(Modifier.fillMaxWidth().padding(12.dp)){Column(Modifier.padding(16.dp)){Text(title,style=MaterialTheme.typography.titleMedium);if(values.isEmpty())Text("暂无数据",Modifier.padding(vertical=24.dp))else{Text("最新 ${"%.1f".format(values.last())} $unit",style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary);MiniLine(values,title)}}}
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
