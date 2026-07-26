package com.fitlog.offline.feature.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.data.NutritionTotal
import com.fitlog.offline.domain.*
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun DashboardFeature(app:FitLogApplication,onTraining:()->Unit,onFood:()->Unit,onBody:()->Unit,onSettings:()->Unit){
    val dao=app.database.dao()
    val settings by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings())
    val today=LocalDate.now().toEpochDay()
    val nutrition by dao.nutritionTotal(today).collectAsStateWithLifecycle(NutritionTotal(0.0,0.0,0.0,0.0,0.0))
    val bodies by dao.bodyRecordsRange(today-89,today).collectAsStateWithLifecycle(emptyList())
    val latestBody by dao.latestBody().collectAsStateWithLifecycle(null)
    val workouts by dao.workouts(100).collectAsStateWithLifecycle(emptyList())
    val muscles by dao.muscleTotals(today-6,today).collectAsStateWithLifecycle(emptyList())
    val foodEntries by dao.foodEntries(today).collectAsStateWithLifecycle(emptyList())
    val scope=rememberCoroutineScope()
    val snack=remember{SnackbarHostState()}
    val todayWorkouts=workouts.filter{it.dateEpochDay==today}
    val recentBody=bodies.takeLast(7)

    fun copySummary(){
        scope.launch {
            val text=withContext(Dispatchers.IO){
                val workoutExercises=dao.allWorkoutExercises().filter{we->todayWorkouts.any{it.id==we.workoutId}}
                val sets=dao.allSets().filter{s->workoutExercises.any{it.id==s.workoutExerciseId}}
                val rounds=dao.allSetRounds().groupBy{it.trainingSetId}
                val workoutDigests=todayWorkouts.map{workout->
                    val workoutSets=sets.filter{s->workoutExercises.any{it.id==s.workoutExerciseId&&it.workoutId==workout.id}}
                    val timingEnd=workout.endedAt?:System.currentTimeMillis()
                    TodayWorkoutDigest(
                        name=workout.name,bodyParts=workout.bodyParts,
                        exercises=workoutExercises.filter{it.workoutId==workout.id}.map{we->
                            val repsOnly=we.recordTypeSnapshot=="自重×次数"
                            TodayExerciseDigest(we.exerciseNameSnapshot,sets.filter{it.workoutExerciseId==we.id}.map{set->
                                val roundRows=rounds[set.id].orEmpty()
                                if(roundRows.isNotEmpty())"${set.setType} ${roundRows.joinToString(" → "){r->if(repsOnly)"${r.reps?:"—"}次" else "${r.weightKg?:"—"}kg×${r.reps?:"—"}"}}"
                                else if(repsOnly)"${set.setType} ${set.reps?:"—"}次"
                                else "${set.setType} ${set.weightKg?:"—"}kg×${set.reps?:"—"}"
                            })
                        },
                        totalDurationMinutes=((timingEnd-workout.startedAt)/1000L).coerceAtLeast(0)/60,
                        formalDurationMinutes=TrainingCalculations.formalDurationSeconds(workout.copy(endedAt=timingEnd),workoutSets)?.div(60)
                    )
                }
                val analysis=if(settings.summaryIncludeAnalysis) {
                    val completedSets=sets.filter{it.completed}
                    val volume=completedSets.sumOf{s->
                        val rr=rounds[s.id].orEmpty()
                        if(rr.isEmpty())TrainingCalculations.volume(s.weightKg?:0.0,s.reps?:0,s.perSideWeight,s.leftReps,s.rightReps)
                        else rr.sumOf{TrainingCalculations.volume(it.weightKg?:0.0,it.reps?:0,s.perSideWeight)}
                    }
                    TodayAnalysisDigest(
                        todayWorkouts.sumOf{it.durationSeconds}/60,
                        completedSets.count{TrainingCalculations.isEffectiveSet(it)},
                        "${UnitConversions.oneDecimal(UnitConversions.weightFromKg(volume,settings.weightUnit))} ${settings.weightUnit}",
                        "${UnitConversions.energyFromKcal(nutrition.kcal,settings.energyUnit).toInt()} ${settings.energyUnit}，蛋白 ${nutrition.protein.toInt()}g，碳水 ${nutrition.carbs.toInt()}g，脂肪 ${nutrition.fat.toInt()}g"
                    )
                } else null
                TodaySummaryBuilder.build(
                    LocalDate.ofEpochDay(today).toString(),
                    "${UnitConversions.oneDecimal(UnitConversions.lengthFromCm(settings.heightCm,settings.lengthUnit))} ${settings.lengthUnit}",
                    latestBody?.let{"${UnitConversions.oneDecimal(UnitConversions.weightFromKg(it.weightKg,settings.weightUnit))} ${settings.weightUnit}"},
                    workoutDigests,
                    foodEntries.map{TodayFoodDigest(it.meal,it.foodNameSnapshot,"${UnitConversions.oneDecimal(UnitConversions.foodFromGrams(it.grams,settings.foodUnit))} ${settings.foodUnit}")},
                    analysis
                )
            }
            (app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("训练·饮食 今日摘要",text))
            snack.showSnackbar("今日摘要已复制")
        }
    }

    Scaffold(snackbarHost={SnackbarHost(snack)}){pad->
        LazyColumn(Modifier.fillMaxSize().padding(pad),contentPadding=PaddingValues(bottom=28.dp)){
            item{
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){Text("今天",style=MaterialTheme.typography.headlineMedium);Text(LocalDate.now().toString())}
                    IconButton(::copySummary){Icon(Icons.Default.ContentCopy,"复制今日摘要")}
                    IconButton(onSettings){Icon(Icons.Default.Settings,"设置")}
                }
            }
            item{DashCard("今日训练",if(todayWorkouts.isEmpty())"尚未训练" else if(todayWorkouts.any{!it.completed})"训练进行中" else "已完成 ${todayWorkouts.size} 次","${todayWorkouts.sumOf{it.durationSeconds}/60} 分钟 · ${todayWorkouts.joinToString{it.bodyParts}.ifBlank{"未设置部位"}}",onTraining)}
            item{DashCard("今日饮食","${UnitConversions.energyFromKcal(nutrition.kcal,settings.energyUnit).toInt()} ${settings.energyUnit}","蛋白 ${nutrition.protein.toInt()}g · 碳水 ${nutrition.carbs.toInt()}g · 脂肪 ${nutrition.fat.toInt()}g · 纤维 ${nutrition.fiber.toInt()}g",onFood)}
            item{DashCard("身体状态",latestBody?.let{"${UnitConversions.oneDecimal(UnitConversions.weightFromKg(it.weightKg,settings.weightUnit))} ${settings.weightUnit}"}?:"暂无体重",if(recentBody.isEmpty())"记录空腹体重和围度" else "7 日平均 ${"%.1f".format(UnitConversions.weightFromKg(recentBody.map{it.weightKg}.average(),settings.weightUnit))} ${settings.weightUnit}",onBody)}
            item{
                Card(Modifier.fillMaxWidth().padding(12.dp)){
                    Column(Modifier.padding(18.dp)){
                        Text("近期变化",style=MaterialTheme.typography.titleMedium)
                        val delta=if(recentBody.size>=2)UnitConversions.weightFromKg(recentBody.last().weightKg-recentBody.first().weightKg,settings.weightUnit) else null
                        Text("近 7 日体重：${delta?.let{"${if(it>=0)"+" else ""}${"%.1f".format(it)} ${settings.weightUnit}"}?:"记录不足"}")
                        Text("本周有效组：${muscles.sumOf{it.effectiveSets}} 组")
                        Text("重点肌群：${muscles.take(3).joinToString{it.muscle}.ifBlank{"暂无"}}")
                    }
                }
            }
        }
    }
}

@Composable
private fun DashCard(title:String,value:String,detail:String,onClick:()->Unit){
    Card(onClick=onClick,modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp)){
        Column(Modifier.padding(18.dp)){
            Text(title,style=MaterialTheme.typography.titleMedium)
            Text(value,style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.primary)
            Text(detail)
        }
    }
}
