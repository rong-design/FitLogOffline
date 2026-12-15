package com.fitlog.offline.export

import com.fitlog.offline.data.*
import androidx.room.withTransaction
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.time.LocalDate
import com.fitlog.offline.domain.TrainingRecordRows
import com.fitlog.offline.domain.UnitConversions

object CsvWriter {
    fun write(headers:List<String>, rows:List<List<Any?>>, out:OutputStream) {
        out.write(byteArrayOf(0xEF.toByte(),0xBB.toByte(),0xBF.toByte()))
        fun cell(v:Any?)="\"${(v?.toString()?:"").replace("\"","\"\"")}\""
        out.writer(StandardCharsets.UTF_8).use { w -> w.appendLine(headers.joinToString(",",transform=::cell)); rows.forEach { w.appendLine(it.joinToString(",",transform=::cell)) } }
    }
}

data class Sheet(val name:String,val headers:List<String>,val rows:List<List<Any?>>)
object XlsxWriter {
    fun write(sheets:List<Sheet>,out:OutputStream) = ZipOutputStream(out).use { z ->
        fun entry(name:String,text:String){ z.putNextEntry(ZipEntry(name));z.write(text.toByteArray());z.closeEntry() }
        entry("[Content_Types].xml","""<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>${sheets.indices.joinToString(""){"<Override PartName=\"/xl/worksheets/sheet${it+1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"}}</Types>""")
        entry("_rels/.rels","""<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        entry("xl/workbook.xml","""<?xml version="1.0"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${sheets.mapIndexed{i,s->"<sheet name=\"${xml(s.name)}\" sheetId=\"${i+1}\" r:id=\"rId${i+1}\"/>"}.joinToString("")}</sheets></workbook>""")
        entry("xl/_rels/workbook.xml.rels","""<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${sheets.indices.joinToString(""){"<Relationship Id=\"rId${it+1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it+1}.xml\"/>"}}</Relationships>""")
        sheets.forEachIndexed { i,s -> val all=listOf(s.headers)+s.rows; entry("xl/worksheets/sheet${i+1}.xml","""<?xml version="1.0"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>${s.headers.indices.joinToString(""){"<col min=\"${it+1}\" max=\"${it+1}\" width=\"${if(it==0)14 else 16}\" customWidth=\"1\"/>"}}</cols><autoFilter ref="A1:${col(s.headers.size)}${all.size}"/><sheetData>${all.mapIndexed{ri,row->"<row r=\"${ri+1}\">"+row.mapIndexed{ci,v-> cell(col(ci+1)+(ri+1),v)}.joinToString("")+"</row>"}.joinToString("")}</sheetData></worksheet>""") }
    }
    private fun cell(ref:String,v:Any?)=when(v){null->"<c r=\"$ref\"/>";is Number->"<c r=\"$ref\"><v>$v</v></c>";is Boolean->"<c r=\"$ref\" t=\"b\"><v>${if(v)1 else 0}</v></c>";else->"<c r=\"$ref\" t=\"inlineStr\"><is><t>${xml(v.toString())}</t></is></c>"}
    private fun col(n:Int):String { var x=n;var s="";while(x>0){x--;s=('A'.code+x%26).toChar()+s;x/=26};return s }
    private fun xml(s:String)=s.filter{it=='\t'||it=='\n'||it=='\r'||it.code>=32}.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
}

class ExportManager(private val dao:FitLogDao,private val db:FitLogDatabase?=null) {
    companion object {
        val SHEET_NAMES=listOf("每日综合","饮食汇总","饮食明细","训练汇总","训练动作","训练组明细","多轮组明细","身体数据","恢复数据","动作数据库","食材数据库","训练模板","训练模板动作","饮食模板","饮食模板食材","分类选项","进度照片","训练统计缓存","营养统计缓存")
    }
    suspend fun sheets(from:Long=Long.MIN_VALUE,to:Long=Long.MAX_VALUE):List<Sheet> = if(db==null)readSheets(from,to)else db.withTransaction{readSheets(from,to)}
    private suspend fun readSheets(from:Long,to:Long):List<Sheet>{
        val foods=dao.allFoodEntries(from,to)
        val workouts=dao.allWorkouts(from,to)
        val body=dao.allBodyRecords(from,to)
        val recovery=dao.allRecoveryRecords(from,to)
        val workoutIds=workouts.map{it.id}.toSet()
        val wes=workoutIds.chunked(500).flatMap{dao.workoutExercisesForWorkouts(it)}
        val weIds=wes.map{it.id}.toSet()
        val sets=weIds.chunked(500).flatMap{dao.setsForExercisesOnce(it)}
        val setIds=sets.map{it.id}.toSet()
        val rounds=setIds.chunked(500).flatMap{dao.roundsForSets(it)}
        val trainingRows=TrainingRecordRows.build(workouts,wes,sets,rounds)
        val trainingTemplates=dao.trainingTemplatesOnce()
        val trainingTemplateItems=trainingTemplates.flatMap{dao.trainingTemplateExercises(it.id)}
        val mealTemplates=dao.mealTemplatesOnce()
        val mealTemplateItems=mealTemplates.flatMap{dao.mealTemplateItems(it.id)}
        val lookupOptions=listOf(LookupTypes.TRAINING_PART,LookupTypes.EQUIPMENT,LookupTypes.MEAL).flatMap{dao.lookupOptionsOnce(it)}
        val photos=dao.allPhotos().filter{it.dateEpochDay in from..to}
        return listOf(
            Sheet("每日综合",listOf("日期","训练次数","训练时长分钟","能量kJ","蛋白质g","体重kg"), (workouts.map{it.dateEpochDay}+foods.map{it.dateEpochDay}+body.map{it.dateEpochDay}).distinct().sorted().map{d->listOf(LocalDate.ofEpochDay(d).toString(),workouts.count{it.dateEpochDay==d},workouts.filter{it.dateEpochDay==d}.sumOf{it.durationSeconds}/60.0,UnitConversions.energyFromKcal(foods.filter{it.dateEpochDay==d}.sumOf{it.actualKcal},"kJ"),foods.filter{it.dateEpochDay==d}.sumOf{it.actualProtein},body.firstOrNull{it.dateEpochDay==d}?.weightKg)}),
            Sheet("饮食汇总",listOf("日期","能量kJ","蛋白质g","碳水g","脂肪g","纤维g","钠mg"),foods.groupBy{it.dateEpochDay}.map{(d,x)->listOf(LocalDate.ofEpochDay(d).toString(),UnitConversions.energyFromKcal(x.sumOf{it.actualKcal},"kJ"),x.sumOf{it.actualProtein},x.sumOf{it.actualCarbs},x.sumOf{it.actualFat},x.sumOf{it.actualFiber},x.mapNotNull{it.actualSodium}.takeIf{it.isNotEmpty()}?.sum())}),
            Sheet("饮食明细",listOf("ID","日期","餐次","食材ID","食材名称快照","生熟快照","重量","单位","每100g能量kJ","每100g蛋白质","每100g碳水","每100g脂肪","每100g纤维","每100g钠mg","实际能量kJ","实际蛋白质","实际碳水","实际脂肪","实际纤维","实际钠mg","备注","排序","创建时间","更新时间"),foods.map{listOf(it.id,LocalDate.ofEpochDay(it.dateEpochDay).toString(),it.meal,it.foodId,it.foodNameSnapshot,it.stateSnapshot,it.grams,it.unit,UnitConversions.energyFromKcal(it.kcal100Snapshot,"kJ"),it.protein100Snapshot,it.carbs100Snapshot,it.fat100Snapshot,it.fiber100Snapshot,it.sodium100Snapshot,UnitConversions.energyFromKcal(it.actualKcal,"kJ"),it.actualProtein,it.actualCarbs,it.actualFat,it.actualFiber,it.actualSodium,it.notes,it.sortIndex,it.createdAt,it.updatedAt)}),
            Sheet("训练汇总",listOf("ID","日期","开始时间","结束时间","时长秒","训练部位","名称","备注","准备度","完成","编辑中"),workouts.map{listOf(it.id,LocalDate.ofEpochDay(it.dateEpochDay).toString(),it.startedAt,it.endedAt,it.durationSeconds,it.bodyParts,it.name,it.notes,it.readiness,it.completed,it.editing)}),
            Sheet("训练动作",listOf("ID","训练ID","动作ID","动作顺序","动作名称快照","肌群快照","记录类型快照","超级组标识","自重快照","负重快照","每侧重量快照"),wes.map{listOf(it.id,it.workoutId,it.exerciseId,it.orderIndex,it.exerciseNameSnapshot,it.muscleSnapshot,it.recordTypeSnapshot,it.supersetGroupId,it.bodyweightSnapshot,it.weightedSnapshot,it.perSideSnapshot)}),
            Sheet(
                "训练组明细",
                listOf("训练ID","训练日期","动作名称","动作顺序","训练动作ID","训练组ID","组序号","组类型","轮次序号","轮次ID","重量kg","次数","组时间秒","备注","超级组标识","完成"),
                trainingRows.map{listOf(it.workoutId,it.date,it.exerciseName,it.exerciseOrder,it.workoutExerciseId,it.setId,it.setIndex,it.setType,it.roundIndex,it.roundId,it.weightKg,it.reps,it.groupTimeSeconds,it.notes,it.supersetGroupId,it.completed)}
            ),
            Sheet("多轮组明细",listOf("轮次ID","训练组ID","动作名称","组序号","轮次","重量kg","次数","组时间秒","超级组标识"),trainingRows.filter{it.roundId!=null}.map{listOf(it.roundId,it.setId,it.exerciseName,it.setIndex,it.roundIndex,it.weightKg,it.reps,it.groupTimeSeconds,it.supersetGroupId)}),
            Sheet("身体数据",listOf("ID","日期","体重kg","体脂率%","骨骼肌kg","腰围cm","胸围cm","臀围cm","大腿围cm","手臂围cm","备注","关联照片路径"),body.map{listOf(it.id,LocalDate.ofEpochDay(it.dateEpochDay).toString(),it.weightKg,it.bodyFatPercent,it.skeletalMuscleKg,it.waistCm,it.chestCm,it.hipCm,it.thighCm,it.armCm,it.notes,it.photoPath)}),
            Sheet("恢复数据",listOf("ID","日期","睡眠小时","睡眠质量","疲劳","酸痛","压力","静息心率","备注"),recovery.map{listOf(it.id,LocalDate.ofEpochDay(it.dateEpochDay).toString(),it.sleepHours,it.sleepQuality,it.fatigue,it.soreness,it.stress,it.restingHeartRate,it.notes)}),
            Sheet("动作数据库",listOf("ID","名称","别名","拼音","拼音首字母","主要肌群","次要肌群","稳定肌群","器械","动作模式","难度","复合动作","单侧动作","自重动作","允许额外负重","记录类型","重量单位","动作说明","技术提示","常见错误","安全提示","负重动作","每侧重量","来源类型","内置","用户创建","收藏","删除","使用次数","最近使用时间","创建时间","更新时间"),dao.allExercises().map{listOf(it.id,it.name,it.aliases,it.pinyin,it.initials,it.primaryMuscle,it.secondaryMuscles,it.stabilizers,it.equipment,it.movementPattern,it.difficulty,it.compound,it.unilateral,it.bodyweight,it.extraLoadAllowed,it.recordType,it.weightUnit,it.instructions,it.techniqueTips,it.commonMistakes,it.safetyTips,it.weightedExercise,it.perSideWeight,it.sourceType,it.builtIn,it.userCreated,it.favorite,it.deleted,it.usageCount,it.lastUsedAt,it.createdAt,it.updatedAt)}),
            Sheet("食材数据库",listOf("ID","名称","别名","拼音","拼音首字母","分类","子分类","生熟","单位","能量kJ/100g","蛋白质g/100g","碳水g/100g","脂肪g/100g","纤维g/100g","糖g/100g","钠mg/100g","钾mg/100g","钙mg/100g","铁mg/100g","可食比例","份量名称","份量克数","来源","置信度","估算值","内置","用户创建","收藏","删除","默认克数","使用次数","最近使用时间","创建时间","更新时间"),dao.allFoods().map{listOf(it.id,it.name,it.aliases,it.pinyin,it.initials,it.category,it.subcategory,it.state,it.unit,UnitConversions.energyFromKcal(it.kcal100,"kJ"),it.protein100,it.carbs100,it.fat100,it.fiber100,it.sugar100,it.sodium100,it.potassium100,it.calcium100,it.iron100,it.edibleRatio,it.servingName,it.servingGrams,it.source,it.confidence,it.estimated,it.builtIn,it.userCreated,it.favorite,it.deleted,it.defaultGrams,it.usageCount,it.lastUsedAt,it.createdAt,it.updatedAt)}),
            Sheet("训练模板",listOf("ID","名称","训练部位","兼容载荷","备注","内置","已删除"),trainingTemplates.map{listOf(it.id,it.name,it.bodyParts,it.payload,it.notes,it.builtIn,it.deleted)}),
            Sheet("训练模板动作",listOf("ID","模板ID","动作ID","顺序","动作名称快照","肌群快照","记录类型快照","默认组数","默认重量kg","默认次数","默认RIR","备注","超级组标识"),trainingTemplateItems.map{listOf(it.id,it.templateId,it.exerciseId,it.orderIndex,it.exerciseNameSnapshot,it.muscleSnapshot,it.recordTypeSnapshot,it.defaultSets,it.defaultWeightKg,it.defaultReps,it.defaultRir,it.notes,it.supersetGroupId)}),
            Sheet("饮食模板",listOf("ID","名称","兼容载荷","备注","内置","已删除"),mealTemplates.map{listOf(it.id,it.name,it.payload,it.notes,it.builtIn,it.deleted)}),
            Sheet("饮食模板食材",listOf("ID","模板ID","食材ID","餐次","顺序","食材名称快照","生熟快照","克数","能量kJ/100g","蛋白质g/100g","碳水g/100g","脂肪g/100g","纤维g/100g","钠mg/100g"),mealTemplateItems.map{listOf(it.id,it.templateId,it.foodId,it.meal,it.orderIndex,it.foodNameSnapshot,it.stateSnapshot,it.grams,UnitConversions.energyFromKcal(it.kcal100Snapshot,"kJ"),it.protein100Snapshot,it.carbs100Snapshot,it.fat100Snapshot,it.fiber100Snapshot,it.sodium100Snapshot)}),
            Sheet("分类选项",listOf("ID","类型","名称","顺序","删除"),lookupOptions.map{listOf(it.id,it.type,it.name,it.orderIndex,it.deleted)}),
            Sheet("进度照片",listOf("ID","日期","本地路径","说明","创建时间"),photos.map{listOf(it.id,LocalDate.ofEpochDay(it.dateEpochDay).toString(),it.localPath,it.caption,it.createdAt)}),
            Sheet("训练统计缓存",listOf("日期","训练次数","时长秒","正式组数","总次数","训练量kg","更新时间"),dao.allTrainingSummaries(from,to).map{listOf(LocalDate.ofEpochDay(it.dateEpochDay).toString(),it.workoutCount,it.durationSeconds,it.workingSets,it.totalReps,it.totalVolumeKg,it.updatedAt)}),
            Sheet("营养统计缓存",listOf("日期","能量kJ","蛋白质g","碳水g","脂肪g","纤维g","钠mg","更新时间"),dao.allNutritionSummaries(from,to).map{listOf(LocalDate.ofEpochDay(it.dateEpochDay).toString(),UnitConversions.energyFromKcal(it.kcal,"kJ"),it.protein,it.carbs,it.fat,it.fiber,it.sodium,it.updatedAt)})
        )
            .also{require(it.map(Sheet::name)==SHEET_NAMES)}
    }
}
