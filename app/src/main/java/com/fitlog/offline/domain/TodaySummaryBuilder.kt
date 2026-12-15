package com.fitlog.offline.domain

data class TodayExerciseDigest(val name:String,val sets:List<String>)
data class TodayTrainingRoundDigest(val label:String,val entries:List<String>,val groupTime:String?=null)
data class TodayTrainingUnitDigest(val title:String,val rounds:List<TodayTrainingRoundDigest>)
data class TodayWorkoutDigest(
    val name:String,
    val bodyParts:String,
    val exercises:List<TodayExerciseDigest>,
    val totalDurationMinutes:Long=0,
    val formalDurationMinutes:Long?=null,
    val trainingUnits:List<TodayTrainingUnitDigest> = emptyList()
)
data class TodayFoodDigest(val meal:String,val name:String,val amount:String)
data class TodayAnalysisDigest(
    val trainingDurationMinutes:Long,
    val workingSets:Int,
    val volume:String,
    val nutrition:String
)

object TodaySummaryBuilder {
    fun build(
        date:String,
        height:String,
        fastingWeight:String?,
        workouts:List<TodayWorkoutDigest>,
        foods:List<TodayFoodDigest>,
        analysis:TodayAnalysisDigest?=null,
        includeGroupTime:Boolean=false
    ):String = buildString {
        appendLine("【今日摘要】$date")
        appendLine()
        appendLine("基本信息")
        appendLine("  身高：$height")
        appendLine("  最近空腹体重：${fastingWeight ?: "暂无记录"}")
        appendLine()
        appendLine("今日训练")
        if(workouts.isEmpty()) appendLine("  未记录")
        workouts.forEachIndexed { workoutIndex,workout ->
            appendLine("${workoutIndex+1}. ${workout.name}｜${workout.bodyParts.ifBlank { "未设置部位" }}")
            appendLine("   训练总时长：${workout.totalDurationMinutes} 分钟；正式组时长：${workout.formalDurationMinutes?.let{"$it 分钟"}?:"暂无"}")
            if(workout.trainingUnits.isNotEmpty())workout.trainingUnits.forEach{unit->
                appendLine("   • ${unit.title}")
                if(unit.rounds.isEmpty())appendLine("     未记录组")
                unit.rounds.forEach{round->
                    appendLine("     ${round.label}：")
                    round.entries.forEach{entry->appendLine("       $entry")}
                    round.groupTime?.let{appendLine("       组时间 $it")}
                }
            }else workout.exercises.forEach { exercise ->
                appendLine("   • ${exercise.name}")
                if(exercise.sets.isEmpty())appendLine("     未记录组")
                else exercise.sets.forEach{set->appendLine("     - $set")}
            }
        }
        if(includeGroupTime&&workouts.isNotEmpty())appendLine("  注：组时间为两组结束之间的时间，包含组间歇与做组时间。")
        appendLine()
        appendLine("今日饮食")
        if(foods.isEmpty()) appendLine("  未记录")
        foods.groupBy{it.meal}.forEach{(meal,entries)->
            appendLine("  $meal")
            entries.forEach{appendLine("    - ${it.name}｜${it.amount}")}
        }
        analysis?.let {
            appendLine()
            appendLine("分析数据（已在设置中开启）")
            appendLine("  训练：${it.trainingDurationMinutes} 分钟｜${it.workingSets} 个正式组｜训练量 ${it.volume}")
            appendLine("  饮食：${it.nutrition}")
        }
    }.trimEnd()
}
