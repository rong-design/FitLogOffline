package com.fitlog.offline.feature.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.BuildConfig
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.backup.*
import com.fitlog.offline.data.FitLogRepository
import com.fitlog.offline.domain.UnitConversions
import com.fitlog.offline.export.*
import com.fitlog.offline.settings.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

private data class RestoreCandidate(val uri:android.net.Uri,val info:BackupInfo)

@Composable fun SettingsFeature(app:FitLogApplication,onBack:()->Unit){
    var sheets by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf(false)}
    if(sheets){com.fitlog.offline.sheets.SheetsScreen(app){sheets=false};return}
    BackHandler(onBack=onBack)
    val repo=remember{SettingsRepository(app)}
    val settingsFlow=remember(repo){repo.settings.map<UserSettings,UserSettings?>{it}}
    val current by settingsFlow.collectAsStateWithLifecycle(null)
    val loadedCurrent=current
    if(loadedCurrent==null){Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()};return}
    var draftState by remember{mutableStateOf<UserSettings?>(null)};val draft=draftState?:loadedCurrent;val dataRepo=remember{FitLogRepository(app.database)};val backup=remember{BackupManager(app,app.database,repo)};val exporter=remember{StreamingExportManager(app,app.database)};val scope=rememberCoroutineScope();var message by remember{mutableStateOf("")};var pendingRestore by remember{mutableStateOf<RestoreCandidate?>(null)};var csvSheet by remember{mutableIntStateOf(0)};var exportRange by remember{mutableStateOf("最近30天")};var customFrom by remember{mutableStateOf(LocalDate.now().minusDays(29).toString())};var customTo by remember{mutableStateOf(LocalDate.now().toString())};var pendingAuto by remember{mutableStateOf<File?>(null)};var danger by remember{mutableStateOf<String?>(null)};var showBackups by remember{mutableStateOf(false)}
    val writer=remember(app){app.writeStore.queue("settings")}
    val saveError by writer.error.collectAsStateWithLifecycle()
    val settingsPending by writer.pending.collectAsStateWithLifecycle()
    val operation by app.dataOperations.state.collectAsStateWithLifecycle()
    var section by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf("个人与单位")}
    fun changeDraft(updated:UserSettings){
        draftState=updated
        val problem=runCatching{updated.validate()}.exceptionOrNull()
        if(problem!=null){message=problem.message?:"请输入有效设置";return}
        message=""
        writer.submit{
            repo.update(updated)
            AutoBackupScheduler.update(app,updated.autoBackup,updated.backupFrequency,updated.backupRetention)
        }
    }
    fun range():Pair<Long,Long>{val today=LocalDate.now();if(exportRange=="自定义"){val from=requireNotNull(runCatching{LocalDate.parse(customFrom)}.getOrNull()){"开始日期格式应为 YYYY-MM-DD"};val to=requireNotNull(runCatching{LocalDate.parse(customTo)}.getOrNull()){"结束日期格式应为 YYYY-MM-DD"};require(from<=to){"开始日期不能晚于结束日期"};return from.toEpochDay() to to.toEpochDay()};val from=when(exportRange){"最近7天"->today.minusDays(6);"最近14天"->today.minusDays(13);"本月"->today.withDayOfMonth(1);"全部"->LocalDate.of(1970,1,1);else->today.minusDays(29)};return from.toEpochDay() to today.toEpochDay()}
    val createBackup=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")){uri->if(uri!=null)app.dataOperations.run("创建并校验完整备份"){
        app.writeStore.flushAll();backup.create(uri)
    }}
    val openRestore=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)app.dataOperations.run("验证待恢复备份"){
        val info=backup.verify(uri);withContext(Dispatchers.Main){pendingRestore=RestoreCandidate(uri,info)}
    }}
    val xlsx=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")){uri->if(uri!=null){
        val r=runCatching{range()};if(r.isFailure)message=r.exceptionOrNull()?.message.orEmpty()else app.dataOperations.run("导出 XLSX：创建快照并逐行写入"){
            app.writeStore.flushAll();val bounds=r.getOrThrow();app.contentResolver.openOutputStream(uri,"w")!!.use{exporter.write(bounds.first,bounds.second,it)}
        }
    }}
    val csv=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->if(uri!=null){
        val r=runCatching{range()};val index=csvSheet
        if(r.isFailure)message=r.exceptionOrNull()?.message.orEmpty()else app.dataOperations.run("导出 CSV：创建快照并逐行写入"){
            app.writeStore.flushAll();val bounds=r.getOrThrow();app.contentResolver.openOutputStream(uri,"w")!!.use{exporter.write(bounds.first,bounds.second,it,index)}
        }
    }}
    val saveAuto=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")){uri->val file=pendingAuto;if(uri!=null&&file!=null)scope.launch{withContext(Dispatchers.IO){app.contentResolver.openOutputStream(uri,"w")!!.use{out->file.inputStream().use{it.copyTo(out)}}};pendingAuto=null;message="自动备份已另存"}}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=28.dp)){
        item{com.fitlog.offline.ui.PageHeader("设置"){IconButton(onBack){Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回")}}}
        item{Text(if(settingsPending>0)"正在保存设置…" else if(saveError==null)"设置已保存到本机" else "设置尚未保存",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(horizontal=16.dp));if(operation.label.isNotBlank()){Column(Modifier.padding(16.dp)){if(operation.busy){LinearProgressIndicator(Modifier.fillMaxWidth());Text("${operation.label}…",style=MaterialTheme.typography.bodySmall)}else Text(if(operation.error==null)"${operation.label}已完成" else "${operation.label}未完成：${operation.error}",color=if(operation.error!=null)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.bodySmall);if(operation.error!=null)TextButton({app.dataOperations.retry()}){Text("重试文件操作")}}};ChoiceRow("设置分组",listOf("个人与单位","训练与摘要","营养目标","外观","数据与备份","维护与隐私"),section){section=it};if(message.isNotBlank())Text(message,Modifier.padding(16.dp),color=MaterialTheme.colorScheme.primary);saveError?.let{Text(it,color=MaterialTheme.colorScheme.error);TextButton({writer.retry()}){Text("重试保存")}}}
        if(section=="个人与单位")item{Section("个人资料");OutlinedTextField(draft.gender,{changeDraft(draft.copy(gender=it))},label={Text("性别")},modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp));OutlinedTextField(draft.birthMonth,{changeDraft(draft.copy(birthMonth=it))},label={Text("出生年月 YYYY-MM")},modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp));NumberSetting("身高 cm",draft.heightCm.toString()){it.toDoubleOrNull()?.let{v->changeDraft(draft.copy(heightCm=v))}}}
        if(section=="个人与单位")item{Section("单位");ChoiceRow("体重/训练",listOf("kg","lb"),draft.weightUnit){changeDraft(draft.copy(weightUnit=it))};ChoiceRow("食材",listOf("g","oz"),draft.foodUnit){changeDraft(draft.copy(foodUnit=it))};ChoiceRow("围度",listOf("cm","in"),draft.lengthUnit){changeDraft(draft.copy(lengthUnit=it))};ChoiceRow("能量",listOf("kcal","kJ"),draft.energyUnit){changeDraft(draft.copy(energyUnit=it))}}
        if(section=="训练与摘要")item{Section("训练设置");com.fitlog.offline.feature.training.TrainingNotificationSwitch(draft.trainingLockScreenEnabled){changeDraft(draft.copy(trainingLockScreenEnabled=it))};SwitchRow("训练时屏幕常亮",draft.trainingKeepScreenOn){changeDraft(draft.copy(trainingKeepScreenOn=it))};Text("训练录入和编辑时保持常亮，离开页面后恢复系统休眠",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(horizontal=16.dp));SwitchRow("显示热身组",draft.showWarmup){changeDraft(draft.copy(showWarmup=it))};ListItem(headlineContent={Text("组时间自动记录")},supportingContent={Text("只在结束训练前记录相邻两组的完成间隔；结束后修改不会写入或重算。")});ListItem(headlineContent={Text("估算 1RM 公式")},supportingContent={Text("1–10 次综合 Epley 与 Brzycki；11–15 次采用 Epley，超过 15 次不估算")})}
        if(section=="营养目标")item{Section("营养目标");NumberSetting("能量 ${draft.energyUnit}",UnitConversions.energyFromKcal(draft.calorieGoal.toDouble(),draft.energyUnit).roundToInt().toString()){it.toDoubleOrNull()?.let{v->changeDraft(draft.copy(calorieGoal=UnitConversions.energyToKcal(v,draft.energyUnit).roundToInt()))}};NumberSetting("蛋白质 g",draft.proteinGoal.toString()){it.toIntOrNull()?.let{v->changeDraft(draft.copy(proteinGoal=v))}};NumberSetting("碳水 g",draft.carbsGoal.toString()){it.toIntOrNull()?.let{v->changeDraft(draft.copy(carbsGoal=v))}};NumberSetting("脂肪 g",draft.fatGoal.toString()){it.toIntOrNull()?.let{v->changeDraft(draft.copy(fatGoal=v))}};NumberSetting("膳食纤维 g",draft.fiberGoal.toString()){it.toIntOrNull()?.let{v->changeDraft(draft.copy(fiberGoal=v))}}}
        if(section=="训练与摘要")item{Section("首页摘要");SwitchRow("包含每组的组时间",draft.summaryIncludeGroupTime){changeDraft(draft.copy(summaryIncludeGroupTime=it))};Text("组时间是相邻两组完成之间的时间；关闭后摘要仍保留训练总时长和正式组时长。",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(start=16.dp,end=16.dp,bottom=8.dp));SwitchRow("复制摘要时包含分析数据",draft.summaryIncludeAnalysis){changeDraft(draft.copy(summaryIncludeAnalysis=it))};Text("关闭时仅复制身高、最近空腹体重、今日训练与今日食材；不会复制能量和营养计算。",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(start=16.dp,end=16.dp,bottom=8.dp))}
        if(section=="外观")item{Section("外观");ChoiceRow("主题",listOf("深色","浅色","跟随系统"),draft.theme){changeDraft(draft.copy(theme=it))};ChoiceRow("界面风格",listOf("克制专业","运动仪表盘","轻盈生活记录"),draft.skin){changeDraft(draft.copy(skin=it))};Text("所有设置在操作或输入后自动保存，无需手动提交。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp))}
        if(section=="数据与备份")item{Section("数据与备份")
            Action("Google Sheets 同步","可选 · 管理连接、同步记录和历史补传"){sheets=true}
            BackupStatus(app,draft.backupRetention)
            Action("创建完整备份","含业务数据、设置、模板和照片，排除同步连接及待发队列",enabled=!operation.busy){createBackup.launch("fitlog_backup_${LocalDate.now()}_${System.currentTimeMillis()}.fitbackup")};Action("从完整备份恢复","逐文件、逐表校验后覆盖，失败自动回滚",enabled=!operation.busy){openRestore.launch(arrayOf("application/zip","application/octet-stream","*/*"))};Action("本地自动备份","查看、验证、删除或另存"){showBackups=true};SwitchRow("启用自动备份",draft.autoBackup){changeDraft(draft.copy(autoBackup=it))};ChoiceRow("频率",listOf("每日","每周"),draft.backupFrequency){changeDraft(draft.copy(backupFrequency=it))};NumberSetting("保留份数",draft.backupRetention.toString()){it.toIntOrNull()?.takeIf{v->v in 1..30}?.let{v->changeDraft(draft.copy(backupRetention=v))}}}
        if(section=="数据与备份")item{Section("数据表格导出");Text("XLSX/CSV 用于查看和分析；需要无损导入时，请使用上方的 .fitbackup 完整备份与恢复。",style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(horizontal=16.dp,vertical=4.dp));ChoiceRow("日期范围",listOf("最近7天","最近14天","最近30天","本月","全部","自定义"),exportRange){exportRange=it};if(exportRange=="自定义")Row(Modifier.fillMaxWidth().padding(horizontal=16.dp)){OutlinedTextField(customFrom,{customFrom=it},label={Text("开始 YYYY-MM-DD")},singleLine=true,modifier=Modifier.weight(1f));OutlinedTextField(customTo,{customTo=it},label={Text("结束 YYYY-MM-DD")},singleLine=true,modifier=Modifier.weight(1f))};Action("导出 XLSX","21 个工作表，按一致性快照逐行导出",enabled=!operation.busy){xlsx.launch("fitlog_${LocalDate.now()}.xlsx")};ChoiceRow("CSV 内容",StreamingExportManager.SHEET_NAMES,StreamingExportManager.SHEET_NAMES[csvSheet.coerceIn(0,StreamingExportManager.SHEET_NAMES.lastIndex)]){csvSheet=StreamingExportManager.SHEET_NAMES.indexOf(it).coerceAtLeast(0)};Action("导出 CSV","UTF-8 BOM，Excel/WPS 中文兼容",enabled=!operation.busy){csv.launch("fitlog_${LocalDate.now()}.csv")}}
        if(section=="维护与隐私")item{Section("维护");Action("重建统计数据","按受影响日期重新计算汇总"){scope.launch{withContext(Dispatchers.IO){dataRepo.rebuildAllSummaries()};message="统计数据已重建"}};Action("恢复默认模板","仅在主动点击时恢复内置训练与饮食模板"){scope.launch{withContext(Dispatchers.IO){app.restoreDefaultTemplates()};message="默认模板已恢复"}};Action("恢复内置动作","取消所有内置动作隐藏"){scope.launch{withContext(Dispatchers.IO){app.database.dao().restoreBuiltInExercises()};message="内置动作已恢复"}};Action("恢复内置食材","取消所有内置食材隐藏"){scope.launch{withContext(Dispatchers.IO){app.database.dao().restoreBuiltInFoods()};message="内置食材已恢复"}};Action("清空训练数据","不可撤销，需要二次确认"){danger="训练"};Action("清空饮食数据","不可撤销，需要二次确认"){danger="饮食"};Action("清空身体数据","不可撤销，需要二次确认"){danger="身体"};Action("清空全部数据","保留内置库并恢复默认状态"){danger="全部"}}
        if(section=="维护与隐私")item{Section("隐私说明");Text("默认离线。仅在主动连接 Google Sheets 后同步所选记录，不收集行为数据。照片、自由备注与完整备份留在本机。覆盖安装会保留原有数据；卸载前请手动备份，卸载可能删除私有目录中的数据。",Modifier.padding(horizontal=16.dp,vertical=8.dp));Text("训练·饮食 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(horizontal=16.dp,vertical=8.dp));}
    }
    pendingRestore?.let{c->AlertDialog(onDismissRequest={pendingRestore=null},title={Text("确认覆盖当前数据？")},text={Text("备份时间：${java.time.Instant.ofEpochMilli(c.info.createdAt)}\n训练 ${c.info.workouts}，饮食 ${c.info.foodEntries}，身体 ${c.info.bodyRecords}\n包含照片：${if(c.info.includesPhotos)"是" else "否"}\n补齐旧模板：训练 ${c.info.repairedTrainingTemplates}，饮食 ${c.info.repairedMealTemplates}（标记为已删除）\n\n恢复会先创建当前数据回滚副本，成功后应用将重启。")},confirmButton={TextButton({pendingRestore=null;app.restoreBackup(c.uri)},enabled=!operation.busy){Text("确认恢复")}},dismissButton={TextButton({pendingRestore=null}){Text("取消")}})}
    danger?.let{kind->AlertDialog(onDismissRequest={danger=null},title={Text("再次确认清空${kind}数据")},text={Text("此操作不可撤销。建议先创建完整备份。同步将暂停，清空全部会解除连接，云端历史保留。")},confirmButton={TextButton({scope.launch{withContext(Dispatchers.IO){app.writeStore.flushAll();app.sheets.stop(forget=kind=="全部");when(kind){"训练"->{app.database.dao().forgetEdits();app.database.dao().clearWorkouts()};"饮食"->app.database.dao().clearFoodEntries();"身体"->{app.database.dao().clearBodyRecords();app.database.dao().clearRecoveryRecords();app.database.dao().clearPhotos();File(app.filesDir,"progress_photos").deleteRecursively()};else->{dataRepo.clearAllData();File(app.filesDir,"progress_photos").deleteRecursively()}}};withContext(Dispatchers.IO){dataRepo.rebuildAllSummaries()};app.undoStore.clearAll();danger=null;message="$kind 数据已清空"}}){Text("确认清空",color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton({danger=null}){Text("取消")}})}
    if(showBackups)LocalBackupsDialog(app,backup,draft.backupRetention,{showBackups=false}){file->pendingAuto=file;saveAuto.launch(file.name)}
}

@Composable private fun Section(text:String){Text(text,style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(start=16.dp,top=12.dp,end=16.dp,bottom=8.dp))}
@Composable private fun Action(title:String,detail:String,enabled:Boolean=true,onClick:()->Unit){ListItem(headlineContent={Text(title)},supportingContent={Text(detail)},modifier=Modifier.clickable(enabled=enabled,onClick=onClick),trailingContent={Icon(Icons.Default.ChevronRight,null)})}
@Composable private fun SwitchRow(title:String,value:Boolean,onChange:(Boolean)->Unit){ListItem(headlineContent={Text(title)},trailingContent={Switch(value,onChange,Modifier.testTag("setting-$title"))})}
@Composable private fun NumberSetting(title:String,value:String,onChange:(String)->Unit){var raw by androidx.compose.runtime.saveable.rememberSaveable(title){mutableStateOf(value)};LaunchedEffect(value){if(raw.toDoubleOrNull()!=value.toDoubleOrNull())raw=value};OutlinedTextField(raw,{raw=it;onChange(it)},label={Text(title)},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp))}
@Composable private fun ChoiceRow(title:String,choices:List<String>,value:String,onChange:(String)->Unit){Column(Modifier.padding(horizontal=16.dp,vertical=6.dp)){Text(title);Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){choices.forEach{choice->FilterChip(value==choice,{onChange(choice)},{Text(choice)})}}}}

@Composable private fun LocalBackupsDialog(app:FitLogApplication,manager:BackupManager,retention:Int,onClose:()->Unit,onSave:(File)->Unit){var files by remember{mutableStateOf(File(app.filesDir,"backups").listFiles()?.filter{it.extension=="fitbackup"}?.sortedByDescending{it.lastModified()}?:emptyList())};var detail by remember{mutableStateOf("")};val scope=rememberCoroutineScope();AlertDialog(onDismissRequest=onClose,title={Text("本地自动备份")},confirmButton={TextButton(onClose){Text("关闭")}},text={if(files.isEmpty())Box(Modifier.height(120.dp),contentAlignment=Alignment.Center){Text("暂无自动备份") }else LazyColumn(Modifier.heightIn(max=480.dp)){item{Text("保留最近 $retention 份 · 应用私有备份",style=MaterialTheme.typography.bodySmall);Text("最近成功：${java.time.Instant.ofEpochMilli(files.first().lastModified()).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()}",style=MaterialTheme.typography.bodySmall)};itemsIndexed(files,key={_,f->f.path}){_,file->ListItem(headlineContent={Text(file.name)},supportingContent={Text("${file.length()/1024} KB · ${java.time.Instant.ofEpochMilli(file.lastModified()).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()}")},trailingContent={Row{IconButton({scope.launch{detail=runCatching{val info=manager.verify(file);"校验通过：训练 ${info.workouts}，饮食 ${info.foodEntries}"}.getOrElse{"校验失败：${it.message}"}}}){Icon(Icons.Default.Verified,"验证")};IconButton({onSave(file)}){Icon(Icons.Default.SaveAlt,"另存")};IconButton({file.delete();files=files.filterNot{it==file}}){Icon(Icons.Default.Delete,"删除")}}})};item{if(detail.isNotBlank())Text(detail,Modifier.padding(8.dp))}}})}

@Composable private fun BackupStatus(app:FitLogApplication,retention:Int){
    val prefs=remember{app.getSharedPreferences("backup_status",android.content.Context.MODE_PRIVATE)}
    var revision by remember{mutableIntStateOf(0)}
    DisposableEffect(prefs){
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,_->revision++}
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    val success=remember(revision){prefs.getLong("success",0)}
    val failure=remember(revision){prefs.getLong("failure",0)}
    fun stamp(ms:Long)=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(java.util.Date(ms))
    if(success>0)Text("最近自动备份  "+stamp(success),Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.bodySmall)
    if(failure>0)Action("重试本地备份",stamp(failure)+" 备份失败，请检查可用空间和本机保存状态"){
        val work=androidx.work.OneTimeWorkRequestBuilder<com.fitlog.offline.backup.AutoBackupWorker>()
            .setInputData(androidx.work.workDataOf("retention" to retention)).build()
        androidx.work.WorkManager.getInstance(app).enqueueUniqueWork("fitlog-local-backup-retry",androidx.work.ExistingWorkPolicy.KEEP,work)
    }
}
