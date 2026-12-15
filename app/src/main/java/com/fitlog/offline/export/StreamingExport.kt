package com.fitlog.offline.export

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.fitlog.offline.data.DatabaseSnapshots
import com.fitlog.offline.data.FitLogDatabase
import java.io.File
import java.io.OutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class StreamingSheet(val name:String,val headers:List<String>,val rows:((List<Any?>)->Unit)->Unit)

/** Only one cursor row and a small XML buffer are retained while writing. */
object StreamingWorkbookWriter {
    fun csv(sheet:StreamingSheet,out:OutputStream){
        out.write(byteArrayOf(-17,-69,-65));out.bufferedWriter(Charsets.UTF_8).use{writer->
            fun row(values:List<Any?>){writer.appendLine(values.joinToString(","){"\"${(it?.toString()?:"").replace("\"","\"\"")}\""})}
            row(sheet.headers);sheet.rows(::row)
        }
    }
    fun xlsx(sheets:List<StreamingSheet>,out:OutputStream)=ZipOutputStream(out.buffered()).use{zip->
        fun entry(path:String,text:String){zip.putNextEntry(ZipEntry(path));zip.write(text.toByteArray());zip.closeEntry()}
        entry("[Content_Types].xml","""<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>${sheets.indices.joinToString(""){"<Override PartName=\"/xl/worksheets/sheet${it+1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"}}</Types>""")
        entry("_rels/.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        entry("xl/workbook.xml","""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${sheets.mapIndexed{i,s->"<sheet name=\"${xml(s.name)}\" sheetId=\"${i+1}\" r:id=\"rId${i+1}\"/>"}.joinToString("")}</sheets></workbook>""")
        entry("xl/_rels/workbook.xml.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${sheets.indices.joinToString(""){"<Relationship Id=\"rId${it+1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it+1}.xml\"/>"}}</Relationships>""")
        sheets.forEachIndexed{i,sheet->
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet${i+1}.xml"))
            val writer=zip.bufferedWriter(Charsets.UTF_8)
            writer.write("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><sheetData>""")
            var index=0
            fun row(values:List<Any?>){index++;check(index<=1_048_576){"工作表超过 Excel 行数上限，请缩小日期范围"};writer.write("<row r=\"$index\">");values.forEachIndexed{c,value->val ref="${col(c+1)}$index";writer.write(when(value){null->"<c r=\"$ref\"/>";is Number->"<c r=\"$ref\"><v>$value</v></c>";else->"<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xml(value.toString())}</t></is></c>"})};writer.write("</row>")}
            row(sheet.headers);sheet.rows(::row)
            writer.write("</sheetData><autoFilter ref=\"A1:${col(sheet.headers.size)}$index\"/></worksheet>");writer.flush();zip.closeEntry()
        }
    }
    private fun col(number:Int):String{var n=number;var s="";while(n>0){n--;s=('A'.code+n%26).toChar()+s;n/=26};return s}
    private fun xml(value:String)=value.filter{it=='\n'||it=='\r'||it=='\t'||it.code>=32}.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
}

class StreamingExportManager(private val context:Context,private val db:FitLogDatabase){
    companion object{val SHEET_NAMES=ExportManager.SHEET_NAMES+listOf("种子状态","训练会话状态")}
    suspend fun write(from:Long,to:Long,out:OutputStream,csvIndex:Int?=null)=withContext(Dispatchers.IO){
        val file=File(context.cacheDir,"export-${java.util.UUID.randomUUID()}.db")
        try{
            DatabaseSnapshots.create(db,file)
            SQLiteDatabase.openDatabase(file.path,null,SQLiteDatabase.OPEN_READONLY).use{sqlite->
                val queries=queries(from,to)
                val sheets=SHEET_NAMES.zip(queries).map{(name,sql)->
                    val columns=sqlite.rawQuery("SELECT * FROM ($sql) LIMIT 0",null).use{it.columnNames.toList()}
                    StreamingSheet(name,columns.map(::label)){consume->sqlite.rawQuery(sql,null).use{cursor->while(cursor.moveToNext())consume(columns.mapIndexed{i,column->read(cursor,i,column)})}}
                }
                if(csvIndex==null)StreamingWorkbookWriter.xlsx(sheets,out)else StreamingWorkbookWriter.csv(sheets[csvIndex],out)
            }
        }finally{file.delete()}
    }
    private fun queries(from:Long,to:Long):List<String>{
        val dates="dateEpochDay BETWEEN $from AND $to"
        val workout="SELECT id FROM workouts WHERE $dates"
        val exercises="SELECT id FROM workout_exercises WHERE workoutId IN ($workout)"
        return listOf(
            "SELECT d.dateEpochDay,(SELECT COUNT(*) FROM workouts w WHERE w.dateEpochDay=d.dateEpochDay AND w.completed=1) AS 已完成训练次数,(SELECT SUM(w.durationSeconds) FROM workouts w WHERE w.dateEpochDay=d.dateEpochDay AND w.completed=1) AS 训练时长秒,(SELECT SUM(f.actualKcal) FROM food_entries f WHERE f.dateEpochDay=d.dateEpochDay) AS actualKcal,(SELECT weightKg FROM body_records b WHERE b.dateEpochDay=d.dateEpochDay) AS weightKg FROM (SELECT dateEpochDay FROM workouts WHERE $dates UNION SELECT dateEpochDay FROM food_entries WHERE $dates UNION SELECT dateEpochDay FROM body_records WHERE $dates UNION SELECT dateEpochDay FROM recovery_records WHERE $dates) d ORDER BY d.dateEpochDay",
            "SELECT dateEpochDay,SUM(actualKcal) AS actualKcal,SUM(actualProtein) AS actualProtein,SUM(actualCarbs) AS actualCarbs,SUM(actualFat) AS actualFat,SUM(actualFiber) AS actualFiber,SUM(actualSodium) AS actualSodium FROM food_entries WHERE $dates GROUP BY dateEpochDay ORDER BY dateEpochDay",
            "SELECT * FROM food_entries WHERE $dates ORDER BY dateEpochDay,meal,sortIndex,id",
            "SELECT * FROM workouts WHERE $dates ORDER BY dateEpochDay,startedAt",
            "SELECT * FROM workout_exercises WHERE workoutId IN ($workout) ORDER BY workoutId,orderIndex",
            "SELECT s.*,e.exerciseNameSnapshot,w.dateEpochDay FROM training_sets s JOIN workout_exercises e ON e.id=s.workoutExerciseId JOIN workouts w ON w.id=e.workoutId WHERE s.workoutExerciseId IN ($exercises) ORDER BY w.dateEpochDay,e.orderIndex,s.setIndex",
            "SELECT r.*,e.exerciseNameSnapshot,s.setIndex FROM training_set_rounds r JOIN training_sets s ON s.id=r.trainingSetId JOIN workout_exercises e ON e.id=s.workoutExerciseId WHERE s.workoutExerciseId IN ($exercises) ORDER BY e.workoutId,e.orderIndex,s.setIndex,r.roundIndex",
            "SELECT * FROM body_records WHERE $dates ORDER BY dateEpochDay","SELECT * FROM recovery_records WHERE $dates ORDER BY dateEpochDay",
            "SELECT * FROM exercises ORDER BY id","SELECT * FROM foods ORDER BY id","SELECT * FROM training_templates ORDER BY id","SELECT * FROM training_template_exercises ORDER BY templateId,orderIndex",
            "SELECT * FROM meal_templates ORDER BY id","SELECT * FROM meal_template_items ORDER BY templateId,orderIndex","SELECT * FROM lookup_options ORDER BY type,orderIndex",
            "SELECT * FROM progress_photos WHERE $dates ORDER BY dateEpochDay","SELECT * FROM daily_training_summaries WHERE $dates ORDER BY dateEpochDay","SELECT * FROM daily_nutrition_summaries WHERE $dates ORDER BY dateEpochDay",
            "SELECT * FROM seed_markers ORDER BY key","SELECT * FROM workout_runtime_state WHERE workoutId IN ($workout) ORDER BY workoutId"
        )
    }
    private fun label(column:String):String=labels[column]?:column
    private fun read(cursor:Cursor,index:Int,column:String):Any?{
        if(cursor.isNull(index))return null
        if(column=="dateEpochDay")return LocalDate.ofEpochDay(cursor.getLong(index)).toString()
        if(column in energyColumns)return cursor.getDouble(index)*4.184
        return when(cursor.getType(index)){Cursor.FIELD_TYPE_INTEGER->cursor.getLong(index);Cursor.FIELD_TYPE_FLOAT->cursor.getDouble(index);else->cursor.getString(index)}
    }
    private val energyColumns=setOf("actualKcal","kcal100Snapshot","kcal100","kcal")
    private val labels=mapOf("dateEpochDay" to "日期","name" to "名称","meal" to "餐次","grams" to "重量g","weightKg" to "重量kg","notes" to "备注","setIndex" to "组序号","roundIndex" to "轮次","reps" to "次数","completed" to "已完成","exerciseNameSnapshot" to "动作名称快照","foodNameSnapshot" to "食材名称快照","stateSnapshot" to "生熟快照","actualKcal" to "实际能量kJ","kcal100Snapshot" to "每100g能量kJ快照","kcal100" to "每100g能量kJ","kcal" to "能量kJ","actualProtein" to "实际蛋白质g","actualCarbs" to "实际碳水g","actualFat" to "实际脂肪g","actualFiber" to "实际纤维g","actualSodium" to "实际钠mg","groupTimeSeconds" to "组间歇秒","bodyParts" to "训练部位","localPath" to "本地路径","caption" to "照片说明","weightUnit" to "重量单位","bodyweightSnapshot" to "自重语义快照","weightedSnapshot" to "负重语义快照","perSideSnapshot" to "每侧重量快照","completionSequence" to "完成顺序","completionBootId" to "完成时设备启动标识","completionElapsedMillis" to "完成时单调时钟毫秒")
}
