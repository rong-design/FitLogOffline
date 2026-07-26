package com.fitlog.offline.domain

import com.fitlog.offline.data.TrainingSetEntity
import com.fitlog.offline.data.WorkoutEntity
import kotlin.math.round

object TrainingCalculations {
    fun effectiveLoad(bodyweight: Double?, extra: Double?, assistance: Double?): Double? = bodyweight?.let { (it + (extra ?: 0.0) - (assistance ?: 0.0)).coerceAtLeast(0.0) }
    fun volume(weight: Double, reps: Int, perSide: Boolean = false, leftReps: Int? = null, rightReps: Int? = null): Double =
        if (leftReps != null || rightReps != null) weight * ((leftReps ?: 0) + (rightReps ?: 0)) else weight * reps * if (perSide) 2 else 1
    /**
     * 综合估算 1RM：1–10 次综合 Epley 与 Brzycki，
     * 11–15 次采用更稳定的 Epley。超过 15 次不提供结果。
     */
    fun estimatedOneRm(weight: Double, reps: Int): Double? {
        if (weight < 0 || reps !in 1..15) return null
        if (reps == 1) return round(weight * 10) / 10
        val epley = weight * (1 + reps / 30.0)
        val estimate = if (reps <= 10) {
            val brzycki = weight * 36.0 / (37.0 - reps)
            (epley + brzycki) / 2.0
        } else {
            epley
        }
        return round(estimate * 10) / 10
    }
    fun isEffectiveSet(set: TrainingSetEntity): Boolean = set.completed && set.setType != "热身组" && (set.rir == null || set.rir <= 3)
    fun formalDurationSeconds(workout:WorkoutEntity,sets:List<TrainingSetEntity>):Long? {
        val end=workout.endedAt?:return null
        val start=sets.asSequence().filter{it.completed&&it.setType!="热身组"}.mapNotNull{it.startedAt}.minOrNull()?:return null
        return ((end-start)/1000L).coerceAtLeast(0)
    }
}

data class Nutrition(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val fiber: Double, val sodium: Double? = null)
object NutritionCalculations {
    fun forWeight(per100: Nutrition, grams: Double): Nutrition { require(grams in 0.0..100_000.0); val f = grams / 100.0; return Nutrition(per100.kcal*f, per100.protein*f, per100.carbs*f, per100.fat*f, per100.fiber*f, per100.sodium?.times(f)) }
}

object BodyCalculations {
    fun rollingAverage(values: List<Double>, window: Int = 7): List<Double> = values.indices.map { i -> values.subList((i-window+1).coerceAtLeast(0), i+1).average() }
    fun weeklyRate(first: Double, last: Double, days: Int): Double = if (days <= 0) 0.0 else (last-first) * 7.0 / days
}
