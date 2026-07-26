package com.fitlog.offline.domain

data class TodayExerciseDigest(val name:String,val sets:List<String>)
data class TodayWorkoutDigest(
    val name:String,
    val bodyParts:String,
    val exercises:List<TodayExerciseDigest>,
    val totalDurationMinutes:Long=0,
    val formalDurationMinutes:Long?=null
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
        analysis:TodayAnalysisDigest?=null
    ):String = buildString {
        appendLine("今日摘要 $date")
        appendLine("身高：$height")
        appendLine("最近空腹体重：${fastingWeight ?: "暂无记录"}")
        appendLine()
        appendLine("今日训练")
        if(workouts.isEmpty()) appendLine("未记录")
        workouts.forEach { workout ->
            appendLine("${workout.name}（${workout.bodyParts.ifBlank { "未设置部位" }}）")
            appendLine("训练总时长：${workout.totalDurationMinutes} 分钟；正式组时长：${workout.formalDurationMinutes?.let{"$it 分钟"}?:"暂无"}")
            workout.exercises.forEach { exercise ->
                appendLine("- ${exercise.name}：${exercise.sets.joinToString("；").ifBlank { "未记录组" }}")
            }
        }
        appendLine()
        appendLine("今日饮食")
        if(foods.isEmpty()) appendLine("未记录")
        foods.forEach { appendLine("- ${it.meal}｜${it.name}｜${it.amount}") }
        analysis?.let {
            appendLine()
            appendLine("分析数据（已在设置中开启）")
            appendLine("训练：${it.trainingDurationMinutes} 分钟，${it.workingSets} 个有效组，训练量 ${it.volume}")
            appendLine("饮食：${it.nutrition}")
        }
    }.trimEnd()
}
