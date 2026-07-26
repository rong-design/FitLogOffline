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
    }

    @Test fun analysisIsOnlyIncludedWhenProvided(){
        val text=TodaySummaryBuilder.build("2026-07-25","175 cm",null,emptyList(),emptyList(),TodayAnalysisDigest(45,12,"3200 kg","2000 kcal"))
        assertTrue(text.contains("分析数据"))
        assertTrue(text.contains("2000 kcal"))
    }
}
