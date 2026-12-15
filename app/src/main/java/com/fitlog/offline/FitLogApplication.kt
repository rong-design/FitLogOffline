package com.fitlog.offline

import android.app.Application
import androidx.room.Room
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.UnitConversions
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import com.fitlog.offline.backup.AutoBackupScheduler
import com.fitlog.offline.settings.SettingsRepository

class FitLogApplication : Application() {
    internal val sheets by lazy{com.fitlog.offline.sheets.SheetsJobs(this)}
    internal val trainingNotifications by lazy {com.fitlog.offline.feature.training.TrainingNotifications(this)}
    val dataOperations by lazy {com.fitlog.offline.session.LocalDataOperations(appScope)}
    val undoStore by lazy { com.fitlog.offline.session.SessionUndoStore(appScope) }
    val writeStore by lazy { com.fitlog.offline.session.SessionWriteStore(appScope) }
    lateinit var database: FitLogDatabase; private set
    val seedState = MutableStateFlow<SeedState>(SeedState.Loading)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onTerminate(){
        // Robolectric ends the Application between scenarios. Finish outstanding Room
        // work before the test environment resets the SQLite connection registry.
        trainingNotifications.close()
        appScope.cancel()
        runBlocking { withTimeoutOrNull(5_000){appScope.coroutineContext.job.join()} }
        if(::database.isInitialized)database.close()
        super.onTerminate()
    }
    override fun onCreate() {
        super.onCreate()
        database = createDatabase()
        appScope.launch { runCatching { com.fitlog.offline.backup.RestoreJournal.recoverAll(this@FitLogApplication,SettingsRepository(this@FitLogApplication));sheets.prepare(database);seed();pruneUnusedPhotos() }.onSuccess { seedState.value = SeedState.Ready }.onFailure { seedState.value = SeedState.Error(it.message ?: "初始化失败") } }
        trainingNotifications
        appScope.launch { seedState.first{it is SeedState.Ready};sheets.observe();runCatching { SettingsRepository(this@FitLogApplication).settings.first().let{AutoBackupScheduler.update(this@FitLogApplication,it.autoBackup,it.backupFrequency,it.backupRetention)} } }
    }
    private fun createDatabase():FitLogDatabase = Room.databaseBuilder(this, FitLogDatabase::class.java, "fitlog.db").addMigrations(Migrations.MIGRATION_1_2,Migrations.MIGRATION_2_3,Migrations.MIGRATION_3_4,Migrations.MIGRATION_4_5,Migrations.MIGRATION_5_6,Migrations.MIGRATION_6_7,Migrations.MIGRATION_7_8,com.fitlog.offline.data.Migrations.MIGRATION_8_9)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING).build()

    fun restoreBackup(uri:android.net.Uri){
        appScope.launch {
            trainingNotifications.invalidate()
            seedState.value=SeedState.Loading
            var changed=false
            val result=runCatching {
                sheets.stop()
                writeStore.flushAll()
                val info=com.fitlog.offline.backup.BackupManager(this@FitLogApplication,database,SettingsRepository(this@FitLogApplication)).restore(uri)
                changed=true
                info
            }
            try {
                if(changed||!database.isOpen){
                    writeStore.clearAll();undoStore.clearAll();database.close()
                    com.fitlog.offline.backup.RestoreJournal.recoverAll(this@FitLogApplication,SettingsRepository(this@FitLogApplication))
                    database=createDatabase();sheets.prepare(database);seed()
                    withContext(Dispatchers.Main){
                        val launch=packageManager.getLaunchIntentForPackage(packageName)?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        if(launch!=null)startActivity(launch)
                    }
                }
                seedState.value=SeedState.Ready
                sheets.observe()
                withContext(Dispatchers.Main){android.widget.Toast.makeText(this@FitLogApplication,if(result.isSuccess)result.getOrNull()?.let{"备份已恢复，补齐旧模板：训练 ${it.repairedTrainingTemplates}，饮食 ${it.repairedMealTemplates}"}?:"备份已恢复" else "恢复未完成：${result.exceptionOrNull()?.message}",android.widget.Toast.LENGTH_LONG).show()}
            }catch(error:Exception){seedState.value=SeedState.Error("恢复保护未能完成，请保留本机数据并重新打开应用：${error.message}")}
        }
    }

    private fun pruneUnusedPhotos(){
        val referenced=database.openHelper.writableDatabase.query("SELECT localPath FROM progress_photos UNION SELECT photoPath FROM body_records WHERE photoPath IS NOT NULL").use{cursor->buildSet{while(cursor.moveToNext())add(cursor.getString(0))}}
        java.io.File(filesDir,"progress_photos").listFiles()?.filter{it.isFile&&it.name.startsWith("photo_")&&it.path !in referenced}?.forEach{it.delete()}
    }

    internal suspend fun seed() {
        val dao=database.dao()
        if (dao.builtInExerciseCount()!=30) assets.open("exercises.tsv").bufferedReader().useLines { lines ->
            lines.drop(1).chunked(100).forEach { batch -> dao.insertExercises(batch.map { r ->
                val c=r.split('\t')
                ExerciseEntity(
                    id=c[0],name=c[1],aliases=c[2],pinyin=c[3],initials=c[4],
                    primaryMuscle=c[5],secondaryMuscles=c[6],equipment=c[7],movementPattern=c[8],
                    difficulty=c[9],compound=c[10]=="1",unilateral=c[11]=="1",bodyweight=c[12]=="1",
                    extraLoadAllowed=c[13]=="1",recordType=c[14],weightUnit=c[15],
                    weightedExercise=c[16]=="1",perSideWeight=c[17]=="1",sourceType=c[18],
                    instructions=c[19],techniqueTips=c[20],commonMistakes=c[21],safetyTips=c[22],
                    builtIn=true,userCreated=false
                )
            }) }
        }
        if (dao.builtInFoodCount()!=65) assets.open("foods.tsv").bufferedReader().useLines { lines ->
            lines.drop(1).chunked(100).forEach { batch -> dao.insertFoods(batch.map { r ->
                val c=r.split('\t')
                FoodIngredientEntity(
                    id=c[0],name=c[1],aliases=c[2],pinyin=c[3],initials=c[4],
                    category=c[5],subcategory=c[6],state=c[7],unit=c[8],
                    kcal100=UnitConversions.energyToKcal(c[9].toDouble(),"kJ"),
                    protein100=c[10].toDouble(),carbs100=c[11].toDouble(),fat100=c[12].toDouble(),
                    fiber100=c[13].toDouble(),sodium100=c[14].toDoubleOrNull(),source=c[15],
                    confidence=c[16],estimated=c[17]=="1",builtIn=true,userCreated=false
                )
            }) }
        }
        if(dao.seedMarker("summary_v9")?.initialized==false){
            FitLogRepository(database).rebuildAllSummaries()
            dao.upsertSeedMarker(SeedMarkerEntity("summary_v9"))
        }
        seedLookupOptions(dao)
        seedTrainingTemplates(dao)
        seedMealTemplates(dao)
    }

    private suspend fun seedLookupOptions(dao:FitLogDao) {
        if(dao.lookupOptionCount(LookupTypes.TRAINING_PART)==0)dao.insertLookupOptions(listOf("胸部","肩部","背部","腿部","手臂").mapIndexed{index,name->LookupOptionEntity(type=LookupTypes.TRAINING_PART,name=name,orderIndex=index)})
        if(dao.lookupOptionCount(LookupTypes.EQUIPMENT)==0)dao.insertLookupOptions(listOf("哑铃","杠铃","固定器械").mapIndexed{index,name->LookupOptionEntity(type=LookupTypes.EQUIPMENT,name=name,orderIndex=index)})
        if(dao.lookupOptionCount(LookupTypes.MEAL)==0)dao.insertLookupOptions(listOf("早餐","上午加餐","午餐","下午加餐","晚餐","夜间加餐","未分类").mapIndexed{index,name->LookupOptionEntity(type=LookupTypes.MEAL,name=name,orderIndex=index)})
    }

    suspend fun restoreDefaultTemplates() {
        seedTrainingTemplates(database.dao(),force=true)
        seedMealTemplates(database.dao(),force=true)
    }

    private suspend fun seedTrainingTemplates(dao:FitLogDao,force:Boolean=false) {
        if(!force&&dao.seedMarker("training_templates")?.initialized==true)return
        val definitions=listOf(
            Triple("胸＋三头＋腹","胸、三头、核心",listOf("user-ex-ef9e375b-cb11-4059-ba99-c55b8affd2ec","user-ex-0871bc3e-3a98-452a-af0e-7b6829398b54","user-ex-081609b6-efa7-4491-b305-013767155798")),
            Triple("背＋二头＋腹","背、二头、核心",listOf("user-ex-9c5fff92-2f79-43c3-8abf-498fc112754a","user-ex-5f8dc8b0-9a6e-47ab-85b2-43f01a2cb31d","user-ex-721c8114-684c-47a4-a73a-57e20d025ecd")),
            Triple("腿","股四头、臀腿",listOf("user-ex-d0d63a7a-850e-4dec-a407-448ca5d7df14","user-ex-c6c3bef0-112e-4106-adba-27b9e0ecaf20","user-ex-ef9a2448-34d1-44e8-abb2-90b5b5f5e900")),
            Triple("肩＋腹","肩、核心",listOf("user-ex-c4746757-e96f-4512-a579-66521dd90316","user-ex-f11685e4-d12b-4c6c-b353-221310e416c2","user-ex-721c8114-684c-47a4-a73a-57e20d025ecd")),
            Triple("上肢力量","胸、背、肩",listOf("user-ex-ef9e375b-cb11-4059-ba99-c55b8affd2ec","user-ex-9c5fff92-2f79-43c3-8abf-498fc112754a","user-ex-c4746757-e96f-4512-a579-66521dd90316")),
            Triple("下肢力量","股四头、臀腿",listOf("user-ex-d0d63a7a-850e-4dec-a407-448ca5d7df14","user-ex-c6c3bef0-112e-4106-adba-27b9e0ecaf20","user-ex-ef9a2448-34d1-44e8-abb2-90b5b5f5e900"))
        )
        if(force)dao.allTrainingTemplatesOnce().filter{it.builtIn&&it.deleted}.forEach{dao.setTrainingTemplateDeleted(it.id,false)}
        val existingBuiltIn=dao.allTrainingTemplatesOnce().filter{it.builtIn}.map{it.name}.toSet()
        definitions.filter{it.first !in existingBuiltIn}.forEach{(name,parts,_) -> dao.insertTrainingTemplate(TrainingTemplateEntity(name=name,bodyParts=parts,payload="curated-v3",builtIn=true))}
        dao.allTrainingTemplatesOnce().filter{it.builtIn && dao.trainingTemplateExercises(it.id).isEmpty()}.forEach{template->
            val ids=definitions.firstOrNull{it.first==template.name}?.third.orEmpty()
            val items=ids.mapIndexedNotNull{index,id->dao.exercise(id)?.let{e->TrainingTemplateExerciseEntity(templateId=template.id,exerciseId=e.id,orderIndex=index,exerciseNameSnapshot=e.name,muscleSnapshot=e.primaryMuscle,recordTypeSnapshot=e.recordType,defaultSets=3,defaultReps=if(index==0)6 else 10,defaultRir=null)}}
            if(items.isNotEmpty())dao.insertTrainingTemplateExercises(items)
        }
        dao.upsertSeedMarker(SeedMarkerEntity("training_templates"))
    }

    private suspend fun seedMealTemplates(dao:FitLogDao,force:Boolean=false) {
        if(!force&&dao.seedMarker("meal_templates")?.initialized==true)return
        val definitions=listOf(
            "高蛋白早餐" to listOf(Triple("fd0025","早餐",60.0),Triple("fd0241","早餐",100.0)),
            "训练前餐" to listOf(Triple("fd0001","下午加餐",100.0),Triple("fd0097","下午加餐",120.0)),
            "训练后餐" to listOf(Triple("fd0001","晚餐",150.0),Triple("fd0097","晚餐",180.0)),
            "简洁午餐" to listOf(Triple("fd0001","午餐",120.0),Triple("fd0097","午餐",150.0),Triple("fd0301","午餐",200.0)),
            "日常加餐" to listOf(Triple("fd0241","上午加餐",60.0),Triple("fd0025","上午加餐",40.0))
        )
        if(force)dao.allMealTemplatesOnce().filter{it.builtIn&&it.deleted}.forEach{dao.setMealTemplateDeleted(it.id,false)}
        val existingBuiltIn=dao.allMealTemplatesOnce().filter{it.builtIn}.map{it.name}.toSet()
        definitions.filter{it.first !in existingBuiltIn}.forEach{(name,foods)->
            val id=dao.insertMealTemplate(MealTemplateEntity(name=name,payload="normalized-v2",builtIn=true))
            val items=foods.mapIndexedNotNull{index,(foodId,meal,grams)->dao.food(foodId)?.let{f->MealTemplateItemEntity(templateId=id,foodId=f.id,meal=meal,orderIndex=index,foodNameSnapshot=f.name,stateSnapshot=f.state,grams=grams,kcal100Snapshot=f.kcal100,protein100Snapshot=f.protein100,carbs100Snapshot=f.carbs100,fat100Snapshot=f.fat100,fiber100Snapshot=f.fiber100,sodium100Snapshot=f.sodium100)}}
            if(items.isNotEmpty())dao.insertMealTemplateItems(items)
        }
        dao.upsertSeedMarker(SeedMarkerEntity("meal_templates"))
    }
}
sealed interface SeedState { data object Loading: SeedState; data object Ready: SeedState; data class Error(val message:String): SeedState }
