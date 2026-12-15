package com.fitlog.offline.feature.body

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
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
import com.fitlog.offline.domain.*
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

@Composable fun BodyFeature(app:FitLogApplication){
    val settings by remember(app){SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings())
    val factory=remember(app){BodyRecordViewModel.Factory(FitLogRepository(app.database),app.writeStore.queue("body"),app.undoStore.history("body"))}
    val model:BodyRecordViewModel=viewModel(key="body-records",factory=factory)
    val today=com.fitlog.offline.ui.todayEpoch()
    LaunchedEffect(today){model.followToday(today)}
    val day by model.day.collectAsStateWithLifecycle()
    val undo by model.undo.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable{mutableIntStateOf(0)}
    Column(Modifier.fillMaxSize()){
        com.fitlog.offline.ui.PageHeader("身体与恢复"){
            IconButton({model.undo()},enabled=undo.undoCount>0&&!undo.busy){Icon(Icons.AutoMirrored.Filled.Undo,"撤销")}
            IconButton({model.redo()},enabled=undo.redoCount>0&&!undo.busy){Icon(Icons.AutoMirrored.Filled.Redo,"反撤销")}
        }
        Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            listOf("测量","恢复","照片").forEachIndexed{i,t->FilterChip(tab==i,{tab=i},{Text(t)})}
        }
        when(tab){0->MeasurementTab(model,day,settings.weightUnit,settings.lengthUnit);1->RecoveryTab(model,day);else->PhotoTab(app)}
    }
}

@Composable private fun DayHeader(day:Long,onDay:(Long)->Unit){
    var pick by remember{mutableStateOf(false)}
    if(pick)com.fitlog.offline.ui.DateSelection(day,{pick=false}){onDay(it);pick=false}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
        IconButton({onDay(day-1)}){Icon(Icons.Default.ChevronLeft,"前一天")}
        TextButton({pick=true}){Text(LocalDate.ofEpochDay(day).toString(),style=MaterialTheme.typography.titleMedium)}
        IconButton({onDay(day+1)}){Icon(Icons.Default.ChevronRight,"后一天")}
    }
}
private fun number(value:Double?)=value?.takeIf{it.isFinite()}?.let{BigDecimal.valueOf(it).setScale(2,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()}.orEmpty()
private fun BodyRecordEntity.value(field:BodyMetric):Double?=when(field){
    BodyMetric.WEIGHT->weightKg;BodyMetric.FAT->bodyFatPercent;BodyMetric.MUSCLE->skeletalMuscleKg;BodyMetric.WAIST->waistCm
    BodyMetric.CHEST->chestCm;BodyMetric.HIP->hipCm;BodyMetric.THIGH->thighCm;BodyMetric.ARM->armCm
}
private fun displayBody(value:Double?,field:BodyMetric,weightUnit:String,lengthUnit:String)=number(value?.let{when(field){
    BodyMetric.WEIGHT,BodyMetric.MUSCLE->UnitConversions.weightFromKg(it,weightUnit);BodyMetric.FAT->it;else->UnitConversions.lengthFromCm(it,lengthUnit)
}})
private fun bodyLabel(field:BodyMetric,weightUnit:String,lengthUnit:String)="${field.label} ${when(field){BodyMetric.WEIGHT,BodyMetric.MUSCLE->weightUnit;BodyMetric.FAT->"%";else->lengthUnit}}${if(field==BodyMetric.WEIGHT)"*" else ""}"
private fun RecoveryRecordEntity.value(field:RecoveryMetric):Double?=when(field){RecoveryMetric.SLEEP->sleepHours;RecoveryMetric.HEART_RATE->restingHeartRate?.toDouble()}
private fun RecoveryRecordEntity.score(field:RecoveryScore):Int?=when(field){RecoveryScore.QUALITY->sleepQuality;RecoveryScore.FATIGUE->fatigue;RecoveryScore.SORENESS->soreness;RecoveryScore.STRESS->stress}

@Composable private fun SaveStatus(model:BodyRecordViewModel,prefix:String){
    val pending by model.pending.collectAsStateWithLifecycle()
    val failure by model.failure.collectAsStateWithLifecycle()
    val errors by model.errors.collectAsStateWithLifecycle()
    val undo by model.undo.state.collectAsStateWithLifecycle()
    val invalid=errors.any{it.key.startsWith("$prefix.")}
    Text(failure?:undo.error?:when{pending>0->"正在保存…";invalid->"请修正无效输入；原有数据未被覆盖";else->"有效输入自动保存；留空不改原值，清空请使用字段右侧按钮"},
        style=MaterialTheme.typography.bodySmall,color=if(failure!=null||undo.error!=null||invalid)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    if(failure!=null)TextButton({model.retry()}){Text("重试未保存操作")}
}

@Composable private fun RecordNumberField(label:String,raw:String,stored:String?,error:String?,onChange:(String)->Unit,
    modifier:Modifier=Modifier,onClear:(()->Unit)?=null,enabled:Boolean=true,integer:Boolean=false){
    OutlinedTextField(raw,onChange,label={Text(label)},placeholder={if(!stored.isNullOrBlank())Text("已存 $stored")},
        trailingIcon=if(onClear!=null){{IconButton(onClear,enabled=enabled){Icon(Icons.AutoMirrored.Filled.Backspace,"清空$label")}}}else null,
        singleLine=true,enabled=enabled,isError=error!=null,keyboardOptions=KeyboardOptions(keyboardType=if(integer)KeyboardType.Number else KeyboardType.Decimal),
        supportingText=if(error!=null){{Text(error)}}else null,modifier=modifier.fillMaxWidth())
}

@Composable private fun MeasurementTab(model:BodyRecordViewModel,day:Long,weightUnit:String,lengthUnit:String){
    val body by model.body.collectAsStateWithLifecycle()
    val record=body?.takeIf{it.dateEpochDay==day}
    val records by model.bodyHistory.collectAsStateWithLifecycle()
    val raw by model.raw.collectAsStateWithLifecycle()
    val errors by model.errors.collectAsStateWithLifecycle()
    val token=rememberSaveable(day,weightUnit,lengthUnit){UUID.randomUUID().toString()}
    LaunchedEffect(token){model.beginEntry("b",token)}
    var more by rememberSaveable{mutableStateOf(false)}
    var editing by remember{mutableStateOf<BodyRecordEntity?>(null)}
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp).testTag("body-scroll"),contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item("day"){DayHeader(day,model::setDay)}
        item("status"){SaveStatus(model,"b");if(record==null)Text("首次记录请先填写空腹体重",style=MaterialTheme.typography.bodySmall)}
        val prior=records.filter{it.dateEpochDay<day}.maxByOrNull{it.dateEpochDay}
        if(record!=null&&prior!=null)item("delta"){
            val diff=UnitConversions.weightFromKg(record.weightKg-prior.weightKg,weightUnit)
            Text("较 ${LocalDate.ofEpochDay(prior.dateEpochDay)}  ${if(diff>0)"+"else ""}${number(diff)} $weightUnit",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
        }
        val fields=if(more)BodyMetric.entries else listOf(BodyMetric.WEIGHT,BodyMetric.FAT,BodyMetric.MUSCLE)
        items(fields,key={it.name}){field->
            RecordNumberField(bodyLabel(field,weightUnit,lengthUnit),raw["b.${field.name}"].orEmpty(),displayBody(record?.value(field),field,weightUnit,lengthUnit),errors["b.${field.name}"],
                {model.bodyNumber(day,field,it,weightUnit,lengthUnit)},modifier=if(field==BodyMetric.WEIGHT)Modifier.testTag("body-weight")else Modifier,
                onClear=if(field!=BodyMetric.WEIGHT&&record?.value(field)!=null){{model.clearBody(day,field)}}else null,enabled=field==BodyMetric.WEIGHT||record!=null)
        }
        item("more"){TextButton({more=!more}){Text(if(more)"收起围度与备注" else "围度与备注")}}
        if(more)item("notes"){
            OutlinedTextField(raw["b.notes"].orEmpty(),{model.bodyNotes(day,it)},label={Text("备注")},placeholder={Text(record?.notes.orEmpty())},minLines=2,enabled=record!=null,modifier=Modifier.fillMaxWidth())
            if(!record?.notes.isNullOrEmpty())TextButton({model.clearBodyNotes(day)}){Text("清空备注")}
        }
        item("history-label"){HorizontalDivider();Text("历史记录",style=MaterialTheme.typography.titleMedium)}
        items(records,key={"history-${it.id}"}){r->ListItem(headlineContent={Text("${displayBody(r.weightKg,BodyMetric.WEIGHT,weightUnit,lengthUnit)} $weightUnit")},
            supportingContent={Text("${LocalDate.ofEpochDay(r.dateEpochDay)} · 体脂 ${number(r.bodyFatPercent).ifBlank{"—"}}% · 腰围 ${displayBody(r.waistCm,BodyMetric.WAIST,weightUnit,lengthUnit).ifBlank{"—"}} $lengthUnit")},
            modifier=Modifier.clickable{editing=r}.testTag("body-history-${r.dateEpochDay}"),trailingContent={Icon(Icons.Default.ChevronRight,"编辑身体记录")} )}
        if(model.hasMoreBodies(records.size))item("load-more"){TextButton({model.moreBodies()}){Text("显示更多历史")}}
    }
    editing?.let{row->BodyHistoryDialog(row,model,weightUnit,lengthUnit){editing=null}}
}

@Composable private fun RecoveryTab(model:BodyRecordViewModel,day:Long){
    val recovery by model.recovery.collectAsStateWithLifecycle()
    val record=recovery?.takeIf{it.dateEpochDay==day}
    val records by model.recoveryHistory.collectAsStateWithLifecycle()
    val raw by model.raw.collectAsStateWithLifecycle()
    val errors by model.errors.collectAsStateWithLifecycle()
    val token=rememberSaveable(day){UUID.randomUUID().toString()}
    LaunchedEffect(token){model.beginEntry("r",token)}
    var editing by remember{mutableStateOf<RecoveryRecordEntity?>(null)}
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp),contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item("day"){DayHeader(day,model::setDay)}
        item("status"){SaveStatus(model,"r")}
        items(RecoveryMetric.entries,key={it.name}){field->RecordNumberField(
            field.label+(if(field==RecoveryMetric.SLEEP)" h" else " 次/分"),raw["r.${field.name}"].orEmpty(),number(record?.value(field)),errors["r.${field.name}"],
            {model.recoveryNumber(day,field,it)},onClear=if(record?.value(field)!=null){{model.clearRecovery(day,field)}}else null,integer=field==RecoveryMetric.HEART_RATE)}
        items(RecoveryScore.entries,key={it.name}){field->NullableScoreRow(field.label,raw["r.${field.name}"]?.toIntOrNull(),record?.score(field)){model.score(day,field,it)}}
        item("notes"){
            OutlinedTextField(raw["r.notes"].orEmpty(),{model.recoveryNotes(day,it)},label={Text("备注")},placeholder={Text(record?.notes.orEmpty())},minLines=2,modifier=Modifier.fillMaxWidth())
            if(!record?.notes.isNullOrEmpty())TextButton({model.clearRecoveryNotes(day)}){Text("清空备注")}
        }
        item("history-label"){HorizontalDivider();Text("历史记录",style=MaterialTheme.typography.titleMedium)}
        items(records,key={"history-${it.id}"}){r->ListItem(headlineContent={Text(LocalDate.ofEpochDay(r.dateEpochDay).toString())},
            supportingContent={Text("睡眠 ${number(r.sleepHours).ifBlank{"—"}}h · 疲劳 ${r.fatigue?:"—"} · 静息心率 ${r.restingHeartRate?:"—"}")},
            modifier=Modifier.clickable{editing=r}.testTag("recovery-history-${r.dateEpochDay}"),trailingContent={Icon(Icons.Default.ChevronRight,"编辑恢复记录")})}
        if(model.hasMoreRecoveries(records.size))item("load-more"){TextButton({model.moreRecoveries()}){Text("显示更多历史")}}
    }
    editing?.let{row->RecoveryHistoryDialog(row,model){editing=null}}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun NullableScoreRow(label:String,value:Int?,stored:Int?,onChange:(Int?)->Unit){
    Column(Modifier.fillMaxWidth()){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text(label,Modifier.weight(1f));if(stored!=null)Text("已存 $stored",style=MaterialTheme.typography.bodySmall)
            if(value!=null||stored!=null)TextButton({onChange(null)}){Text("清空$label")}
        }
        FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){(1..5).forEach{score->FilterChip(value==score,{onChange(score)},{Text(score.toString())})}}
    }
}

@Composable private fun BodyHistoryDialog(row:BodyRecordEntity,model:BodyRecordViewModel,weightUnit:String,lengthUnit:String,onClose:()->Unit){
    val errors by model.errors.collectAsStateWithLifecycle()
    var deleting by remember{mutableStateOf(false)}
    val values=remember(row.id,weightUnit,lengthUnit){mutableStateMapOf<BodyMetric,String>().apply{BodyMetric.entries.forEach{put(it,displayBody(row.value(it),it,weightUnit,lengthUnit))}}}
    var notes by remember(row.id){mutableStateOf(row.notes)}
    AlertDialog(onDismissRequest=onClose,title={Text("编辑 ${LocalDate.ofEpochDay(row.dateEpochDay)}")},text={
        LazyColumn(Modifier.heightIn(max=480.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            item{Text("有效输入自动保存；留空保留原值，清空请点右侧按钮",style=MaterialTheme.typography.bodySmall)}
            items(BodyMetric.entries,key={it.name}){field->RecordNumberField(bodyLabel(field,weightUnit,lengthUnit),values[field].orEmpty(),null,errors["hb.${row.dateEpochDay}.${field.name}"],
                {values[field]=it;model.bodyNumber(row.dateEpochDay,field,it,weightUnit,lengthUnit,false)},onClear=if(field!=BodyMetric.WEIGHT){{values[field]="";model.clearBody(row.dateEpochDay,field,false)}}else null)}
            item{OutlinedTextField(notes,{notes=it;model.bodyNotes(row.dateEpochDay,it,false)},label={Text("备注")},modifier=Modifier.fillMaxWidth());TextButton({notes="";model.clearBodyNotes(row.dateEpochDay,false)}){Text("清空备注")}}
            item{TextButton({deleting=true}){Text("删除这条记录",color=MaterialTheme.colorScheme.error)}}
        }
    },confirmButton={TextButton(onClose){Text("关闭")}})
    if(deleting)AlertDialog(onDismissRequest={deleting=false},title={Text("删除这条身体记录？")},text={Text("删除后可通过顶部撤销恢复。")},confirmButton={TextButton({model.deleteBody(row.dateEpochDay);onClose()}){Text("删除")}},dismissButton={TextButton({deleting=false}){Text("取消")}})
}

@Composable private fun RecoveryHistoryDialog(row:RecoveryRecordEntity,model:BodyRecordViewModel,onClose:()->Unit){
    val errors by model.errors.collectAsStateWithLifecycle()
    var deleting by remember{mutableStateOf(false)}
    val values=remember(row.id){mutableStateMapOf<RecoveryMetric,String>().apply{RecoveryMetric.entries.forEach{put(it,number(row.value(it)))}}}
    val scores=remember(row.id){mutableStateMapOf<RecoveryScore,Int?>().apply{RecoveryScore.entries.forEach{put(it,row.score(it))}}}
    var notes by remember(row.id){mutableStateOf(row.notes)}
    AlertDialog(onDismissRequest=onClose,title={Text("编辑 ${LocalDate.ofEpochDay(row.dateEpochDay)}")},text={
        LazyColumn(Modifier.heightIn(max=480.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            item{Text("有效输入自动保存；留空保留原值，清空请点右侧按钮",style=MaterialTheme.typography.bodySmall)}
            items(RecoveryMetric.entries,key={it.name}){field->RecordNumberField(field.label,values[field].orEmpty(),null,errors["hr.${row.dateEpochDay}.${field.name}"],
                {values[field]=it;model.recoveryNumber(row.dateEpochDay,field,it,false)},onClear={values[field]="";model.clearRecovery(row.dateEpochDay,field,false)},integer=field==RecoveryMetric.HEART_RATE)}
            items(RecoveryScore.entries,key={it.name}){field->NullableScoreRow(field.label,scores[field],null){value->scores[field]=value;model.score(row.dateEpochDay,field,value,false)}}
            item{OutlinedTextField(notes,{notes=it;model.recoveryNotes(row.dateEpochDay,it,false)},label={Text("备注")},modifier=Modifier.fillMaxWidth());TextButton({notes="";model.clearRecoveryNotes(row.dateEpochDay,false)}){Text("清空备注")}}
            item{TextButton({deleting=true}){Text("删除这条记录",color=MaterialTheme.colorScheme.error)}}
        }
    },confirmButton={TextButton(onClose){Text("关闭")}})
    if(deleting)AlertDialog(onDismissRequest={deleting=false},title={Text("删除这条恢复记录？")},text={Text("删除后可通过顶部撤销恢复。")},confirmButton={TextButton({model.deleteRecovery(row.dateEpochDay);onClose()}){Text("删除")}},dismissButton={TextButton({deleting=false}){Text("取消")}})
}

@Composable private fun PhotoTab(app:FitLogApplication){
    val dao=app.database.dao();val photos by dao.photos().collectAsStateWithLifecycle(emptyList());val scope=rememberCoroutineScope();var preparing by remember{mutableStateOf(false)};var pendingCaption by remember{mutableStateOf("正面")};var pendingDay by remember{mutableLongStateOf(LocalDate.now().toEpochDay())};var editing by remember{mutableStateOf<ProgressPhotoEntity?>(null)};var deleting by remember{mutableStateOf<ProgressPhotoEntity?>(null)};var photoError by remember{mutableStateOf<String?>(null)}
    val writer=remember(app){app.writeStore.queue("body")}
    val failure by writer.error.collectAsStateWithLifecycle()
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->if(uri!=null){
        val date=pendingDay;val caption=pendingCaption
        writer.submit{
            val dir=File(app.filesDir,"progress_photos").apply{mkdirs()}
            val ext=app.contentResolver.getType(uri)?.substringAfter('/')?.filter{it.isLetterOrDigit()}?.take(5)?:"jpg"
            val out=File(dir,"photo_${java.util.UUID.randomUUID()}.$ext")
            try {
                app.contentResolver.openInputStream(uri)!!.use{input->out.outputStream().use{input.copyTo(it)}}
                val draft=ProgressPhotoEntity(dateEpochDay=date,localPath=out.absolutePath,caption=caption)
                val id=dao.insertPhoto(draft)
                val row=draft.copy(id=id)
                app.undoStore.history("body").record(com.fitlog.offline.session.SessionUndoEntry({dao.deletePhoto(row)},{dao.insertPhoto(row)},"添加照片"))
            }catch(error:Exception){out.delete();throw error}
        }
    }}

    var preview by remember{mutableStateOf<ProgressPhotoEntity?>(null)}
    Column(Modifier.fillMaxSize()){
        failure?.let{Row(Modifier.padding(16.dp)){Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.weight(1f));TextButton({writer.retry()}){Text("重试")}}}
        Button({preparing=true},Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp)){Icon(Icons.Default.AddAPhoto,null);Text("选择进度照片")}
        if(photos.isEmpty())Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text("照片仅保存在本机")}
        else LazyVerticalGrid(GridCells.Adaptive(160.dp),contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            gridItems(photos,key={it.id}){photo->
                var bitmap by remember(photo.localPath){mutableStateOf<android.graphics.Bitmap?>(null)}
                var loading by remember(photo.localPath){mutableStateOf(true)}
                LaunchedEffect(photo.localPath){runCatching{PhotoThumbnails.load(photo.localPath)}.onSuccess{bitmap=it}.onFailure{photoError="照片读取失败"};loading=false}
                Card(Modifier.fillMaxWidth()){
                    Box(Modifier.fillMaxWidth().aspectRatio(.85f).clickable{preview=photo},contentAlignment=Alignment.Center){
                        if(bitmap!=null)Image(bitmap!!.asImageBitmap(),"查看${photo.caption}大图",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
                        else if(loading)CircularProgressIndicator()else Text("无法预览",style=MaterialTheme.typography.bodySmall)
                    }
                    Column(Modifier.padding(horizontal=10.dp,vertical=8.dp)){
                        Text(LocalDate.ofEpochDay(photo.dateEpochDay).toString(),style=MaterialTheme.typography.labelLarge)
                        Text(photo.caption.ifBlank{"未分类"},style=MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){IconButton({editing=photo}){Icon(Icons.Default.Edit,"编辑照片信息")};IconButton({deleting=photo}){Icon(Icons.Default.DeleteOutline,"删除照片")}}
                    }
                }
            }
        }
    }
    preview?.let{photo->Dialog(onDismissRequest={preview=null},properties=DialogProperties(usePlatformDefaultWidth=false)){
        var image by remember(photo.localPath){mutableStateOf<android.graphics.Bitmap?>(null)}
        var loaded by remember(photo.localPath){mutableStateOf(false)}
        LaunchedEffect(photo.localPath){image=PhotoThumbnails.load(photo.localPath,2048);loaded=true}
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.fillMaxSize().safeDrawingPadding()){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("${LocalDate.ofEpochDay(photo.dateEpochDay)} · ${photo.caption}",Modifier.weight(1f).padding(16.dp));IconButton({preview=null}){Icon(Icons.Default.Close,"关闭大图")}}
                Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){if(image!=null)Image(image!!.asImageBitmap(),"进度照片大图",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)else if(loaded)Text("照片无法读取")else CircularProgressIndicator()}
            }
        }
    }}
    photoError?.let{message->AlertDialog(onDismissRequest={photoError=null},title={Text("照片")},text={Text(message)},confirmButton={TextButton({photoError=null}){Text("关闭")}})}
    deleting?.let{photo->AlertDialog(onDismissRequest={deleting=null},title={Text("删除这张照片？")},text={Text("删除后可在本次应用会话中撤销。")},confirmButton={TextButton({app.writeStore.queue("body").submit{dao.deletePhoto(photo);app.undoStore.history("body").record(com.fitlog.offline.session.SessionUndoEntry({dao.insertPhoto(photo)},{dao.deletePhoto(photo)},"进度照片"))};deleting=null}){Text("删除")}},dismissButton={TextButton({deleting=null}){Text("取消")}})}
    if(preparing)PhotoInfoDialog(null,onClose={preparing=false}){day,caption->pendingDay=day;pendingCaption=caption;preparing=false;picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}
    editing?.let{photo->PhotoInfoDialog(photo,onClose={editing=null}){day,caption->writer.submit{dao.updatePhoto(photo.copy(dateEpochDay=day,caption=caption))};editing=null}}
}

@Composable private fun PhotoInfoDialog(initial:ProgressPhotoEntity?,onClose:()->Unit,onSave:(Long,String)->Unit){
    var date by remember(initial?.id){mutableStateOf(LocalDate.ofEpochDay(initial?.dateEpochDay?:LocalDate.now().toEpochDay()).toString())};var type by remember(initial?.id){mutableStateOf(initial?.caption?.takeIf{it in listOf("正面","侧面","背面","自定义")}?:if(initial==null)"正面" else "自定义")};var custom by remember(initial?.id){mutableStateOf(initial?.caption?.takeUnless{it in listOf("正面","侧面","背面")}?:"")};val parsed=runCatching{LocalDate.parse(date).toEpochDay()}.getOrNull()
    AlertDialog(onDismissRequest=onClose,title={Text(if(initial==null)"照片信息" else "编辑照片信息")},text={Column{OutlinedTextField(date,{date=it},label={Text("日期 YYYY-MM-DD*")},singleLine=true,modifier=Modifier.fillMaxWidth());Text("照片类型",Modifier.padding(top=8.dp));Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("正面","侧面","背面","自定义").forEach{value->FilterChip(type==value,{type=value},{Text(value)})}};if(type=="自定义")OutlinedTextField(custom,{custom=it},label={Text("自定义说明")},modifier=Modifier.fillMaxWidth())}},confirmButton={TextButton({parsed?.let{onSave(it,if(type=="自定义")custom.trim().ifBlank{"自定义"} else type)}},enabled=parsed!=null){Text(if(initial==null)"选择照片" else "保存")}},dismissButton={TextButton(onClose){Text("取消")}})
}
