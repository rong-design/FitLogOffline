package com.fitlog.offline.domain

import com.fitlog.offline.data.BodyRecordEntity
import com.fitlog.offline.data.RecoveryRecordEntity

enum class BodyMetric(val label:String,val min:Double,val max:Double) {
    WEIGHT("空腹体重",20.0,500.0), FAT("体脂率",0.0,100.0), MUSCLE("骨骼肌量",0.0,500.0),
    WAIST("腰围",0.0,500.0), CHEST("胸围",0.0,500.0), HIP("臀围",0.0,500.0),
    THIGH("大腿围",0.0,500.0), ARM("手臂围",0.0,500.0)
}
enum class RecoveryMetric(val label:String,val min:Double,val max:Double) {
    SLEEP("睡眠小时",0.0,24.0), HEART_RATE("静息心率",20.0,250.0)
}
enum class RecoveryScore(val label:String) { QUALITY("睡眠质量"), FATIGUE("疲劳"), SORENESS("酸痛"), STRESS("压力") }

/** Absent keys preserve stored values; present null explicitly clears an optional field. */
data class BodyPatch(val values:Map<BodyMetric,Double?> = emptyMap(),val notes:String?=null)
data class RecoveryPatch(val values:Map<RecoveryMetric,Double?> = emptyMap(),val scores:Map<RecoveryScore,Int?> = emptyMap(),val notes:String?=null)

object RecordPatches {
    fun body(old:BodyRecordEntity?,day:Long,patch:BodyPatch):BodyRecordEntity {
        require(old==null||old.dateEpochDay==day){"记录日期不匹配"}
        patch.values.forEach{(field,value)->
            require(field!=BodyMetric.WEIGHT||value!=null){"体重为必填项；删除整条记录请使用删除入口"}
            require(value==null||(value.isFinite()&&value in field.min..field.max)){"${field.label}超出有效范围"}
        }
        val weight=if(patch.values.containsKey(BodyMetric.WEIGHT))patch.values[BodyMetric.WEIGHT]else old?.weightKg
        require(weight!=null){"首次记录请先填写体重"}
        val source=old?:BodyRecordEntity(dateEpochDay=day,weightKg=weight)
        fun value(key:BodyMetric,previous:Double?)=if(patch.values.containsKey(key))patch.values[key]else previous
        return source.copy(weightKg=weight,bodyFatPercent=value(BodyMetric.FAT,source.bodyFatPercent),
            skeletalMuscleKg=value(BodyMetric.MUSCLE,source.skeletalMuscleKg),waistCm=value(BodyMetric.WAIST,source.waistCm),
            chestCm=value(BodyMetric.CHEST,source.chestCm),hipCm=value(BodyMetric.HIP,source.hipCm),
            thighCm=value(BodyMetric.THIGH,source.thighCm),armCm=value(BodyMetric.ARM,source.armCm),notes=patch.notes?:source.notes)
    }
    fun recovery(old:RecoveryRecordEntity?,day:Long,patch:RecoveryPatch):RecoveryRecordEntity {
        require(old==null||old.dateEpochDay==day){"记录日期不匹配"}
        patch.values.forEach{(field,value)->
            require(value==null||(value.isFinite()&&value in field.min..field.max&&(field!=RecoveryMetric.HEART_RATE||value%1.0==0.0))){"${field.label}超出有效范围"}
        }
        patch.scores.forEach{(field,value)->require(value==null||value in 1..5){"${field.label}需为 1–5 分"}}
        val source=old?:RecoveryRecordEntity(dateEpochDay=day)
        fun value(key:RecoveryMetric,previous:Double?)=if(patch.values.containsKey(key))patch.values[key]else previous
        fun score(key:RecoveryScore,previous:Int?)=if(patch.scores.containsKey(key))patch.scores[key]else previous
        return source.copy(sleepHours=value(RecoveryMetric.SLEEP,source.sleepHours),
            restingHeartRate=value(RecoveryMetric.HEART_RATE,source.restingHeartRate?.toDouble())?.toInt(),
            sleepQuality=score(RecoveryScore.QUALITY,source.sleepQuality),fatigue=score(RecoveryScore.FATIGUE,source.fatigue),
            soreness=score(RecoveryScore.SORENESS,source.soreness),stress=score(RecoveryScore.STRESS,source.stress),notes=patch.notes?:source.notes)
    }
}
