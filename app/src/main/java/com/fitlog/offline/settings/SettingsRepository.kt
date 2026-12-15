package com.fitlog.offline.settings

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore("settings")
@Serializable
data class UserSettings(val skin:String="克制专业",val gender:String="男",val birthMonth:String="1995-09",val heightCm:Double=175.0,val weightUnit:String="kg",val foodUnit:String="g",val lengthUnit:String="cm",val energyUnit:String="kcal",val theme:String="浅色",val dynamicColor:Boolean=false,val calorieGoal:Int=2400,val proteinGoal:Int=160,val carbsGoal:Int=260,val fatGoal:Int=70,val fiberGoal:Int=30,val defaultRir:Int=2,val restSeconds:Int=0,val showRpe:Boolean=true,val showWarmup:Boolean=true,val trainingKeepScreenOn:Boolean=true,val trainingLockScreenEnabled:Boolean=false,val autoBackup:Boolean=false,val backupRetention:Int=7,val backupFrequency:String="每日",val summaryIncludeAnalysis:Boolean=false,val summaryIncludeGroupTime:Boolean=false,val weightSteps:Map<String,Double> = emptyMap())
fun UserSettings.validate(){
    require(heightCm.isFinite()&&heightCm in 20.0..300.0){"身高需为 20–300 cm"}
    require(calorieGoal in 1..20000&&listOf(proteinGoal,carbsGoal,fatGoal,fiberGoal).all{it in 0..5000}){"营养目标超出有效范围"}
    require(backupRetention in 1..30){"备份保留份数需为 1–30"}
    require(weightUnit in listOf("kg","lb")&&foodUnit in listOf("g","oz")&&lengthUnit in listOf("cm","in")&&energyUnit in listOf("kcal","kJ")){"不支持的单位"}
    require(weightSteps.values.all{it in listOf(0.5,1.0,1.25,2.5,5.0)}){"重量步长无效"}
}
class SettingsRepository(private val context:Context) {
    companion object {private val writeMutex=Mutex()}
    suspend fun <T> coordinateSnapshot(action:suspend ()->T):T=writeMutex.withLock{action()}
    private object K { val lockScreen=booleanPreferencesKey("training_lock_screen_enabled"); val keepScreenOn=booleanPreferencesKey("training_keep_screen_on"); val skin=stringPreferencesKey("skin"); val weightSteps=stringPreferencesKey("weight_steps"); val gender=stringPreferencesKey("gender"); val birth=stringPreferencesKey("birth"); val height=doublePreferencesKey("height");val weightUnit=stringPreferencesKey("weight_unit");val foodUnit=stringPreferencesKey("food_unit");val lengthUnit=stringPreferencesKey("length_unit");val energyUnit=stringPreferencesKey("energy_unit"); val theme=stringPreferencesKey("theme");val dynamic=booleanPreferencesKey("dynamic"); val kcal=intPreferencesKey("kcal"); val protein=intPreferencesKey("protein"); val carbs=intPreferencesKey("carbs"); val fat=intPreferencesKey("fat"); val fiber=intPreferencesKey("fiber");val rir=intPreferencesKey("rir"); val rest=intPreferencesKey("rest");val rpe=booleanPreferencesKey("show_rpe");val warmup=booleanPreferencesKey("show_warmup"); val auto=booleanPreferencesKey("auto_backup");val retention=intPreferencesKey("retention");val frequency=stringPreferencesKey("backup_frequency");val summaryAnalysis=booleanPreferencesKey("summary_analysis");val summaryGroupTime=booleanPreferencesKey("summary_group_time") }
    val settings=context.dataStore.data.map { p -> UserSettings(skin=p[K.skin]?:"克制专业",gender=p[K.gender]?:"男",birthMonth=p[K.birth]?:"1995-09",heightCm=p[K.height]?:175.0,weightUnit=p[K.weightUnit]?:"kg",foodUnit=p[K.foodUnit]?:"g",lengthUnit=p[K.lengthUnit]?:"cm",energyUnit=p[K.energyUnit]?:"kcal",theme=p[K.theme]?:"浅色",dynamicColor=p[K.dynamic]?:false,calorieGoal=p[K.kcal]?:2400,proteinGoal=p[K.protein]?:160,carbsGoal=p[K.carbs]?:260,fatGoal=p[K.fat]?:70,fiberGoal=p[K.fiber]?:30,defaultRir=p[K.rir]?:2,restSeconds=p[K.rest]?:0,showRpe=p[K.rpe]?:true,showWarmup=p[K.warmup]?:true,trainingKeepScreenOn=p[K.keepScreenOn]?:true,trainingLockScreenEnabled=p[K.lockScreen]?:false,autoBackup=p[K.auto]?:false,backupRetention=p[K.retention]?:7,backupFrequency=p[K.frequency]?:"每日",summaryIncludeAnalysis=p[K.summaryAnalysis]?:false,summaryIncludeGroupTime=p[K.summaryGroupTime]?:false,weightSteps=decodeSteps(p[K.weightSteps])) }
    suspend fun update(s:UserSettings)=writeMutex.withLock { context.dataStore.edit { p -> p[K.skin]=s.skin;p[K.gender]=s.gender;p[K.birth]=s.birthMonth;p[K.height]=s.heightCm;p[K.weightUnit]=s.weightUnit;p[K.foodUnit]=s.foodUnit;p[K.lengthUnit]=s.lengthUnit;p[K.energyUnit]=s.energyUnit;p[K.theme]=s.theme;p[K.dynamic]=s.dynamicColor;p[K.kcal]=s.calorieGoal;p[K.protein]=s.proteinGoal;p[K.carbs]=s.carbsGoal;p[K.fat]=s.fatGoal;p[K.fiber]=s.fiberGoal;p[K.rir]=s.defaultRir;p[K.rest]=s.restSeconds;p[K.rpe]=s.showRpe;p[K.warmup]=s.showWarmup;p[K.keepScreenOn]=s.trainingKeepScreenOn;p[K.lockScreen]=s.trainingLockScreenEnabled;p[K.auto]=s.autoBackup;p[K.retention]=s.backupRetention;p[K.frequency]=s.backupFrequency;p[K.summaryAnalysis]=s.summaryIncludeAnalysis;p[K.summaryGroupTime]=s.summaryIncludeGroupTime;p[K.weightSteps]=Json.encodeToString(MapSerializer(String.serializer(),Double.serializer()),s.weightSteps) } }
    private fun decodeSteps(raw:String?):Map<String,Double> = runCatching {
        if(raw==null)emptyMap()else Json.decodeFromString(MapSerializer(String.serializer(),Double.serializer()),raw)
    }.getOrDefault(emptyMap())
    suspend fun setWeightStep(key:String,kg:Double) {
        require(kg in listOf(0.5,1.0,1.25,2.5,5.0))
        writeMutex.withLock {context.dataStore.edit { p->
            p[K.weightSteps]=Json.encodeToString(MapSerializer(String.serializer(),Double.serializer()),decodeSteps(p[K.weightSteps])+(key to kg))
        } }
    }
    suspend fun snapshot():ByteArray=Json.encodeToString(UserSettings.serializer(),settings.first()).toByteArray()
    suspend fun restoreSnapshot(bytes:ByteArray){val snapshot=Json.decodeFromString(UserSettings.serializer(),bytes.decodeToString());snapshot.validate();update(snapshot)}
}
