package com.fitlog.offline

import com.fitlog.offline.domain.*
import org.junit.Assert.*
import org.junit.Test

class TodaySummaryBuilderTest {
    @Test fun defaultSummaryContainsRawRecordsButNoAnalysis(){
        val text=TodaySummaryBuilder.build(
            "2026-07-25","175 cm","80 kg",
            listOf(TodayWorkoutDigest("胸部","胸部",listOf(TodayExerciseDigest("卧推",listOf("正式组 80kg×8"))),52,45)),
            listOf(TodayFoodDigest("早餐","燕麦","60 g"))
        )
        assertTrue(text.contains("身高：175 cm"))
        assertTrue(text.contains("卧推"))
        assertTrue(text.contains("燕麦"))
        assertTrue(text.contains("训练总时长：52 分钟；正式组时长：45 分钟"))
        assertFalse(text.contains("分析数据"))
        assertFalse(text.contains("蛋白"))
        assertFalse(text.contains("组时间为两组结束之间的时间"))
    }

    @Test fun analysisIsOnlyIncludedWhenProvided(){
        val text=TodaySummaryBuilder.build("2026-07-25","175 cm",null,emptyList(),emptyList(),TodayAnalysisDigest(45,12,"3200 kg","2000 kcal"))
        assertTrue(text.contains("分析数据"))
        assertTrue(text.contains("2000 kcal"))
    }

    @Test fun multiRoundSummaryKeepsEveryRoundAndGroupTimeExplanationOnce(){
        val rounds=listOf(
            "第1组 第1轮 · 100kg×6 · 组时间 45秒",
            "第1组 第2轮 · 90kg×8",
            "第1组 第3轮 · 80kg×10"
        )
        val text=TodaySummaryBuilder.build("2026-07-26","175 cm",null,listOf(TodayWorkoutDigest("腿","腿",listOf(TodayExerciseDigest("深蹲",rounds)))),emptyList(),includeGroupTime=true)
        rounds.forEach{assertTrue(text.contains(it))}
        assertEquals(1,"组时间为两组结束之间的时间，包含组间歇与做组时间。".toRegex().findAll(text).count())
    }

    @Test fun supersetSummaryUsesOneTitleAndAlignedExerciseRows(){
        val unit=TodayTrainingUnitDigest(
            "哑铃锤式弯举+仰卧举腿+卷腹(超级组)",
            listOf(TodayTrainingRoundDigest("第1组",listOf("哑铃锤式弯举 · 单侧 15.0kg × 15次","仰卧举腿 · 自重 · 15次","卷腹 · 自重 · 20次"),"50秒"))
        )
        val workout=TodayWorkoutDigest("手臂","手臂",emptyList(),trainingUnits=listOf(unit))
        val text=TodaySummaryBuilder.build("2026-07-26","175 cm",null,listOf(workout),emptyList(),includeGroupTime=true)
        assertTrue(text.contains("哑铃锤式弯举+仰卧举腿+卷腹(超级组)"))
        assertEquals(1,"(超级组)".toRegex(RegexOption.LITERAL).findAll(text).count())
        assertTrue(text.contains("第1组："))
        assertTrue(text.contains("哑铃锤式弯举 · 单侧 15.0kg × 15次"))
        assertTrue(text.contains("仰卧举腿 · 自重 · 15次"))
        assertTrue(text.contains("组时间 50秒"))
    }
}
