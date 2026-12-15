package com.fitlog.offline.domain

import com.fitlog.offline.data.*
import com.fitlog.offline.settings.UserSettings
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// Explicit allowlist. No notes, credentials, file names or device clock identities.
@Serializable data class SetFact(
    val exercise:Long,val movement:String,val muscle:String,val cluster:String?,val set:Long,val index:Int,
    val type:String,val round:Int?,val kg:Double?,val reps:Int?,val left:Int?,val right:Int?,
    val body:Boolean,val perSide:Boolean,val extra:Boolean,val done:Boolean,val interval:Int?,
    val rir:Double?,val rpe:Double?,val belt:Boolean,val gear:Boolean
) {
    val working get()=done&&type!="热身组"
    val volume get()=if(working)TrainingCalculations.volume(kg?:0.0,reps?:0,perSide,left,right)else 0.0
    val count get()=if(left!=null||right!=null)(left?:0)+(right?:0)else reps?:0
    fun text(unit:String):String{
        val value=when{body->"自重";else->(if(perSide)"每侧 " else if(extra)"额外负重 " else "")+
            (kg?.let{decimal(UnitConversions.weightFromKg(it,unit))+" $unit"}?:"未记录")}
        return value+" × "+(if(left!=null||right!=null)"左 ${left?:"—"} / 右 ${right?:"—"} 次" else "${reps?.toString()?:"未记录"} 次")
    }
}
fun decimal(value:Double)=java.math.BigDecimal.valueOf(value).setScale(2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

@Serializable data class ExerciseFact(val id:Long,val name:String,val cluster:String?,val rows:List<SetFact>)
@Serializable data class SessionFact(val id:Long,val title:String,val parts:String,val start:Long,val end:Long?,
    val duration:Long,val formal:Long?,val exercises:List<ExerciseFact>){
    val rows get()=exercises.flatMap{it.rows}
    val volume get()=rows.sumOf{it.volume}
    val working get()=rows.filter{it.working}.distinctBy{it.set}.size
    fun digest(settings:UserSettings):TodayWorkoutDigest {
        val groups=exercises.groupBy{it.cluster?:"single-${it.id}"}
        return TodayWorkoutDigest(title+(if(end==null)"（进行中）" else ""),parts,emptyList(),duration/60,formal?.div(60),
            groups.values.map{members->
                val grouped=members.size>1
                val name=members.joinToString("＋"){it.name}+(if(grouped)"（超级组）" else "")
                val units=members.flatMap{it.rows}.groupBy{it.index}.toSortedMap()
                TodayTrainingUnitDigest(name,units.map{(i,sets)->
                    TodayTrainingRoundDigest("第${i}组",sets.map{r->
                        (if(grouped)r.movement+" · " else "")+r.type+(r.round?.let{" · 第${it}轮"}?:"")+
                            " · "+r.text(settings.weightUnit)+(if(r.done)"" else " · 未完成")
                    },if(settings.summaryIncludeGroupTime)sets.firstNotNullOfOrNull{it.interval}?.groupTimeText()else null)
                })
            })
    }
    fun summary(settings:UserSettings=UserSettings(summaryIncludeGroupTime=true)):String=buildString{
        val d=digest(settings)
        appendLine("${d.name}｜${d.bodyParts}")
        appendLine("总时长 ${duration/60} 分钟 · 正式 ${formal?.let{it/60}?:"—"} 分钟 · $working 组 · ${decimal(UnitConversions.weightFromKg(volume,settings.weightUnit))} ${settings.weightUnit}")
        for(unit in d.trainingUnits){
            appendLine(unit.title)
            for(round in unit.rounds){
                appendLine(round.label+" · "+round.entries.joinToString("\n    "))
                round.groupTime?.let{appendLine("    组时间 $it")}
            }
        }
    }.trimEnd()
}

suspend fun FitLogDao.sessionFact(w:WorkoutEntity):SessionFact {
    val moves=workoutExercisesOnce(w.id)
    val sets=moves.chunked(400).flatMap{chunk->setsForExercisesOnce(chunk.map{it.id})}
    val rounds=sets.filter{it.usesRounds()}.chunked(400).flatMap{chunk->roundsForSets(chunk.map{it.id})}.groupBy{it.trainingSetId}
    val end=w.endedAt?:System.currentTimeMillis()
    return SessionFact(w.id,w.name,w.bodyParts,w.startedAt,w.endedAt,if(w.completed)w.durationSeconds else ((end-w.startedAt)/1000).coerceAtLeast(0),
        TrainingCalculations.formalDurationSeconds(w.copy(endedAt=end),sets),moves.map{e->
            ExerciseFact(e.id,e.exerciseNameSnapshot,e.supersetGroupId,sets.filter{it.workoutExerciseId==e.id}.flatMap{s->
                val list:List<TrainingSetRoundEntity?> = rounds[s.id].orEmpty().ifEmpty{listOf(null)}
                list.map{r->SetFact(e.id,e.exerciseNameSnapshot,e.muscleSnapshot,e.supersetGroupId,s.id,s.setIndex,s.setType,
                    r?.roundIndex,if(r==null)s.weightKg else r.weightKg,if(r==null)s.reps else r.reps,
                    s.leftReps.takeIf{r==null},s.rightReps.takeIf{r==null},e.bodyweightSnapshot?: (e.recordTypeSnapshot=="自重×次数"),
                    s.perSideWeight,e.weightedSnapshot==true,s.completed,s.groupTimeSeconds.takeIf{r==null||r.roundIndex==1},s.rir,s.rpe,s.belt,s.protectiveGear)}
            })
        })
}

data class DayReport(val day:Long,val training:List<SessionFact>,val food:List<FoodEntryEntity>,
    val body:BodyRecordEntity?,val recovery:RecoveryRecordEntity?,val recent:BodyRecordEntity?){
    val date get()=LocalDate.ofEpochDay(day).toString()
    val empty get()=training.isEmpty()&&food.isEmpty()&&body==null&&recovery==null
    fun summary(s:UserSettings):String{
        val completed=training.filter{it.end!=null}
        fun amount(n:Double)=decimal(n)
        val analysis=if(!s.summaryIncludeAnalysis)null else TodayAnalysisDigest(completed.sumOf{it.duration}/60,completed.sumOf{it.working},
            "${amount(UnitConversions.weightFromKg(completed.sumOf{it.volume},s.weightUnit))} ${s.weightUnit}",
            if(food.isEmpty())"未记录" else buildString{
                append("${amount(UnitConversions.energyFromKcal(food.sumOf{it.actualKcal},s.energyUnit))} ${s.energyUnit}")
                append("，蛋白质 ${amount(food.sumOf{it.actualProtein})} g，碳水 ${amount(food.sumOf{it.actualCarbs})} g，脂肪 ${amount(food.sumOf{it.actualFat})} g")
                append("，纤维 ${amount(food.sumOf{it.actualFiber})} g，钠 ")
                append(if(food.any{it.actualSodium==null})"记录不完整" else "${amount(food.sumOf{it.actualSodium!!})} mg")
            })
        val base=TodaySummaryBuilder.build(date,"${amount(UnitConversions.lengthFromCm(s.heightCm,s.lengthUnit))} ${s.lengthUnit}",
            recent?.let{"${amount(UnitConversions.weightFromKg(it.weightKg,s.weightUnit))} ${s.weightUnit}（${LocalDate.ofEpochDay(it.dateEpochDay)}）"},
            training.map{it.digest(s)},food.map{TodayFoodDigest(it.meal,it.foodNameSnapshot,"${amount(UnitConversions.foodFromGrams(it.grams,s.foodUnit))} ${s.foodUnit}")},analysis,s.summaryIncludeGroupTime)
        return buildString{
            append(base)
            body?.let{b->
                append("\n\n身体测量")
                b.bodyFatPercent?.let{append("\n体脂率 ${amount(it)}%")}
                b.skeletalMuscleKg?.let{append("\n骨骼肌 ${amount(UnitConversions.weightFromKg(it,s.weightUnit))} ${s.weightUnit}")}
                listOf("腰围" to b.waistCm,"胸围" to b.chestCm,"臀围" to b.hipCm,"腿围" to b.thighCm,"臂围" to b.armCm).forEach{(label,x)->
                    x?.let{append("\n$label ${amount(UnitConversions.lengthFromCm(it,s.lengthUnit))} ${s.lengthUnit}")}}
            }
            recovery?.let{r->
                append("\n\n恢复")
                r.sleepHours?.let{append("\n睡眠 ${amount(it)} 小时")}
                r.restingHeartRate?.let{append("\n静息心率 $it 次/分")}
                listOf("睡眠质量" to r.sleepQuality,"疲劳" to r.fatigue,"酸痛" to r.soreness,"压力" to r.stress).forEach{(label,x)->x?.let{append("\n$label $it/5")}}
            }
        }
    }
}

suspend fun FitLogDao.report(day:Long,includeActive:Boolean=false):DayReport {
    val sessions=allWorkouts(day,day).filter{includeActive||it.completed&&!it.editing}.map{sessionFact(it)}
    val previous=if(includeActive)emptyList() else baselines(day).map{Json.decodeFromString<SessionFact>(it.snapshot)}
    return DayReport(day,(sessions+previous).sortedBy{it.start},foodEntriesOnce(day),bodyOnce(day),recoveryOnce(day),bodyAt(day))
}
