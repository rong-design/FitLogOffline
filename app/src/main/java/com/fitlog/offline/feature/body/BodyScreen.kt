package com.fitlog.offline.feature.body

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@Composable fun BodyFeature(app:FitLogApplication){val dao=app.database.dao();val settings by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings());var tab by remember{mutableIntStateOf(0)};var day by remember{mutableLongStateOf(LocalDate.now().toEpochDay())};Column(Modifier.fillMaxSize()){Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){Text("身体与恢复",style=MaterialTheme.typography.headlineMedium)};Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("测量","恢复","照片").forEachIndexed{i,t->FilterChip(tab==i,{tab=i},{Text(t)})}};when(tab){0->MeasurementTab(app,day,settings.weightUnit,settings.lengthUnit,{day=it});1->RecoveryTab(app,day,{day=it});else->PhotoTab(app)}}}

@Composable private fun DayHeader(day:Long,onDay:(Long)->Unit){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){IconButton({onDay(day-1)}){Icon(Icons.Default.ChevronLeft,"前一天")};Text(LocalDate.ofEpochDay(day).toString(),style=MaterialTheme.typography.titleMedium);IconButton({onDay(day+1)}){Icon(Icons.Default.ChevronRight,"后一天")}}}

@Composable private fun MeasurementTab(app:FitLogApplication,day:Long,weightUnit:String,lengthUnit:String,onDay:(Long)->Unit){
    val dao=app.database.dao()
    val records by dao.bodyRecords().collectAsStateWithLifecycle(emptyList())
    val old=records.firstOrNull{it.dateEpochDay==day}
    var weight by remember(day,weightUnit){mutableStateOf("")}
    var fat by remember(day){mutableStateOf("")}
    var muscle by remember(day,weightUnit){mutableStateOf("")}
    var waist by remember(day,lengthUnit){mutableStateOf("")}
    var chest by remember(day,lengthUnit){mutableStateOf("")}
    var hip by remember(day,lengthUnit){mutableStateOf("")}
    var thigh by remember(day,lengthUnit){mutableStateOf("")}
    var arm by remember(day,lengthUnit){mutableStateOf("")}
    var notes by remember(day){mutableStateOf("")}
    var status by remember(day){mutableStateOf("输入后自动保存")}
    fun draft():BodyRecordEntity?{
        val w=weight.toDoubleOrNull()?.let{UnitConversions.weightToKg(it,weightUnit)}?.takeIf{it in 20.0..500.0}?:return null
        return BodyRecordEntity(id=old?.id?:0,dateEpochDay=day,weightKg=w,bodyFatPercent=fat.toDoubleOrNull(),skeletalMuscleKg=muscle.toDoubleOrNull()?.let{UnitConversions.weightToKg(it,weightUnit)},waistCm=waist.toDoubleOrNull()?.let{UnitConversions.lengthToCm(it,lengthUnit)},chestCm=chest.toDoubleOrNull()?.let{UnitConversions.lengthToCm(it,lengthUnit)},hipCm=hip.toDoubleOrNull()?.let{UnitConversions.lengthToCm(it,lengthUnit)},thighCm=thigh.toDoubleOrNull()?.let{UnitConversions.lengthToCm(it,lengthUnit)},armCm=arm.toDoubleOrNull()?.let{UnitConversions.lengthToCm(it,lengthUnit)},notes=notes.trim())
    }
    val currentDraft by rememberUpdatedState(draft())
    LaunchedEffect(weight,fat,muscle,waist,chest,hip,thigh,arm,notes){
        if(listOf(weight,fat,muscle,waist,chest,hip,thigh,arm,notes).all{it.isBlank()})return@LaunchedEffect
        delay(650)
        val row=currentDraft
        if(row==null)status="空腹体重需在 20–500 kg 之间" else {withContext(Dispatchers.IO){dao.upsertBody(row)};status="已自动保存"}
    }
    DisposableEffect(day){
        onDispose{currentDraft?.let{row->app.appScope.launch{dao.upsertBody(row)}}}
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp)){
        item{
            DayHeader(day,onDay)
            Text(status,style=MaterialTheme.typography.bodySmall,color=if(status=="已自动保存")MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            NumberField(weight,{weight=it},"晨起空腹体重 $weightUnit*","body-weight")
            NumberField(fat,{fat=it},"体脂率 %")
            NumberField(muscle,{muscle=it},"骨骼肌量 $weightUnit")
            NumberField(waist,{waist=it},"腰围 $lengthUnit")
            NumberField(chest,{chest=it},"胸围 $lengthUnit")
            NumberField(hip,{hip=it},"臀围 $lengthUnit")
            NumberField(thigh,{thigh=it},"大腿围 $lengthUnit")
            NumberField(arm,{arm=it},"手臂围 $lengthUnit")
            OutlinedTextField(notes,{notes=it},label={Text("备注")},minLines=2,modifier=Modifier.fillMaxWidth())
            HorizontalDivider(Modifier.padding(vertical=12.dp))
            Text("历史",style=MaterialTheme.typography.titleMedium)
        }
        items(records,key={it.id}){r->ListItem(headlineContent={Text("${UnitConversions.oneDecimal(UnitConversions.weightFromKg(r.weightKg,weightUnit))} $weightUnit")},supportingContent={Text("${LocalDate.ofEpochDay(r.dateEpochDay)} · 体脂 ${r.bodyFatPercent?:"—"}% · 腰围 ${r.waistCm?.let{UnitConversions.oneDecimal(UnitConversions.lengthFromCm(it,lengthUnit))}?:"—"}$lengthUnit")})}
    }
}
@Composable private fun NumberField(value:String,set:(String)->Unit,label:String,tag:String?=null){OutlinedTextField(value,{set(it.filter{c->c.isDigit()||c=='.'})},label={Text(label)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,modifier=Modifier.fillMaxWidth().then(if(tag==null)Modifier else Modifier.testTag(tag)))}

@Composable private fun RecoveryTab(app:FitLogApplication,day:Long,onDay:(Long)->Unit){
    val dao=app.database.dao()
    val records by dao.recoveryRecords().collectAsStateWithLifecycle(emptyList())
    val old=records.firstOrNull{it.dateEpochDay==day}
    var sleep by remember(day){mutableStateOf("")}
    var quality by remember(day){mutableStateOf<Int?>(null)}
    var fatigue by remember(day){mutableStateOf<Int?>(null)}
    var soreness by remember(day){mutableStateOf<Int?>(null)}
    var stress by remember(day){mutableStateOf<Int?>(null)}
    var heartRate by remember(day){mutableStateOf("")}
    var notes by remember(day){mutableStateOf("")}
    var status by remember(day){mutableStateOf("默认无数据，输入后自动保存")}
    fun draft():RecoveryRecordEntity?{
        val any=listOf(sleep,heartRate,notes).any{it.isNotBlank()}||listOf(quality,fatigue,soreness,stress).any{it!=null}
        if(!any)return null
        val h=sleep.toDoubleOrNull()
        val hr=heartRate.toIntOrNull()
        if(h!=null&&h !in 0.0..24.0)return null
        if(hr!=null&&hr !in 20..250)return null
        return RecoveryRecordEntity(id=old?.id?:0,dateEpochDay=day,sleepHours=h,sleepQuality=quality,fatigue=fatigue,soreness=soreness,stress=stress,restingHeartRate=hr,notes=notes.trim())
    }
    val currentDraft by rememberUpdatedState(draft())
    LaunchedEffect(sleep,quality,fatigue,soreness,stress,heartRate,notes){
        if(currentDraft==null&&listOf(sleep,heartRate,notes).all{it.isBlank()}&&listOf(quality,fatigue,soreness,stress).all{it==null})return@LaunchedEffect
        delay(650)
        val row=currentDraft
        if(row==null)status="睡眠需为 0–24 小时，心率需为 20–250 次/分" else {withContext(Dispatchers.IO){dao.upsertRecovery(row)};status="已自动保存"}
    }
    DisposableEffect(day){onDispose{currentDraft?.let{row->app.appScope.launch{dao.upsertRecovery(row)}}}}
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp)){
        item{
            DayHeader(day,onDay)
            Text(status,style=MaterialTheme.typography.bodySmall,color=if(status=="已自动保存")MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(sleep,{sleep=it.filter{c->c.isDigit()||c=='.'}},label={Text("睡眠小时")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
            NumberField(heartRate,{heartRate=it},"静息心率 次/分")
            NullableScoreRow("睡眠质量",quality){quality=it}
            NullableScoreRow("疲劳",fatigue){fatigue=it}
            NullableScoreRow("酸痛",soreness){soreness=it}
            NullableScoreRow("压力",stress){stress=it}
            OutlinedTextField(notes,{notes=it},label={Text("备注")},minLines=2,modifier=Modifier.fillMaxWidth())
            HorizontalDivider(Modifier.padding(vertical=12.dp))
        }
        items(records,key={it.id}){r->ListItem(headlineContent={Text(LocalDate.ofEpochDay(r.dateEpochDay).toString())},supportingContent={Text("睡眠 ${r.sleepHours?:"—"}h · 质量 ${r.sleepQuality?:"—"} · 疲劳 ${r.fatigue?:"—"} · 静息心率 ${r.restingHeartRate?:"—"}")})}
    }
}

@Composable private fun NullableScoreRow(label:String,value:Int?,onChange:(Int?)->Unit){
    Column(Modifier.fillMaxWidth().padding(vertical=4.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));if(value!=null)TextButton({onChange(null)}){Text("清除")}}
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){(1..5).forEach{score->FilterChip(value==score,{onChange(score)},{Text(score.toString())})}}
    }
}

@Composable private fun PhotoTab(app:FitLogApplication){
    val dao=app.database.dao();val photos by dao.photos().collectAsStateWithLifecycle(emptyList());val scope=rememberCoroutineScope();var preparing by remember{mutableStateOf(false)};var pendingCaption by remember{mutableStateOf("正面")};var pendingDay by remember{mutableLongStateOf(LocalDate.now().toEpochDay())};var editing by remember{mutableStateOf<ProgressPhotoEntity?>(null)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->if(uri!=null)scope.launch(Dispatchers.IO){val dir=File(app.filesDir,"progress_photos").apply{mkdirs()};val ext=app.contentResolver.getType(uri)?.substringAfter('/')?.take(5)?:"jpg";val out=File(dir,"photo_${System.currentTimeMillis()}.$ext");app.contentResolver.openInputStream(uri)!!.use{input->out.outputStream().use{input.copyTo(it)}};dao.insertPhoto(ProgressPhotoEntity(dateEpochDay=pendingDay,localPath=out.absolutePath,caption=pendingCaption))}}
    Column(Modifier.fillMaxSize()){Button({preparing=true},Modifier.fillMaxWidth().padding(16.dp)){Icon(Icons.Default.AddAPhoto,null);Text("选择进度照片")};if(photos.isEmpty())Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text("照片仅保存在本机") }else LazyColumn{items(photos,key={it.id}){p->val bitmap=remember(p.localPath){BitmapFactory.decodeFile(p.localPath)};Card(Modifier.fillMaxWidth().padding(12.dp)){Column{if(bitmap!=null)Image(bitmap.asImageBitmap(),"${LocalDate.ofEpochDay(p.dateEpochDay)}${p.caption}进度照片",Modifier.fillMaxWidth().height(220.dp),contentScale=ContentScale.Crop);Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(LocalDate.ofEpochDay(p.dateEpochDay).toString());Text(p.caption.ifBlank{"未分类"},style=MaterialTheme.typography.bodySmall)};IconButton({editing=p}){Icon(Icons.Default.Edit,"编辑照片信息")};IconButton({scope.launch(Dispatchers.IO){File(p.localPath).delete();dao.deletePhoto(p)}}){Icon(Icons.Default.Delete,"删除照片")}}}}}}}
    if(preparing)PhotoInfoDialog(null,onClose={preparing=false}){day,caption->pendingDay=day;pendingCaption=caption;preparing=false;picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}
    editing?.let{photo->PhotoInfoDialog(photo,onClose={editing=null}){day,caption->scope.launch(Dispatchers.IO){dao.updatePhoto(photo.copy(dateEpochDay=day,caption=caption))};editing=null}}
}

@Composable private fun PhotoInfoDialog(initial:ProgressPhotoEntity?,onClose:()->Unit,onSave:(Long,String)->Unit){
    var date by remember(initial?.id){mutableStateOf(LocalDate.ofEpochDay(initial?.dateEpochDay?:LocalDate.now().toEpochDay()).toString())};var type by remember(initial?.id){mutableStateOf(initial?.caption?.takeIf{it in listOf("正面","侧面","背面","自定义")}?:if(initial==null)"正面" else "自定义")};var custom by remember(initial?.id){mutableStateOf(initial?.caption?.takeUnless{it in listOf("正面","侧面","背面")}?:"")};val parsed=runCatching{LocalDate.parse(date).toEpochDay()}.getOrNull()
    AlertDialog(onDismissRequest=onClose,title={Text(if(initial==null)"照片信息" else "编辑照片信息")},text={Column{OutlinedTextField(date,{date=it},label={Text("日期 YYYY-MM-DD*")},singleLine=true,modifier=Modifier.fillMaxWidth());Text("照片类型",Modifier.padding(top=8.dp));Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("正面","侧面","背面","自定义").forEach{value->FilterChip(type==value,{type=value},{Text(value)})}};if(type=="自定义")OutlinedTextField(custom,{custom=it},label={Text("自定义说明")},modifier=Modifier.fillMaxWidth())}},confirmButton={TextButton({parsed?.let{onSave(it,if(type=="自定义")custom.trim().ifBlank{"自定义"} else type)}},enabled=parsed!=null){Text(if(initial==null)"选择照片" else "保存")}},dismissButton={TextButton(onClose){Text("取消")}})
}
