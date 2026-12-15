package com.fitlog.offline.sheets

import com.fitlog.offline.data.SheetsVersion
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal class HttpProblem(val status:Int,val seconds:Long):IOException()
internal fun obj(vararg fields:Pair<String,Any?>)=JSONObject().apply{fields.forEach{put(it.first,it.second)}}
internal fun JSONArray.list()=List(length()){opt(it).takeUnless{v->v==JSONObject.NULL}}
internal interface SheetsTransport {
    fun meta():JSONObject
    fun read(ranges:List<String>):List<List<List<Any?>>>
    fun write(requests:List<JSONObject>)
}

internal class SheetsApi(private val token:String,private val active:()->Boolean):SheetsTransport {
    companion object {
        private val client=OkHttpClient.Builder().callTimeout(55,TimeUnit.SECONDS).connectTimeout(15,TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        fun authorized(account:ServiceAccount,active:()->Boolean):SheetsApi =
            SheetsApi(account.token(client){Publication.configured&&active()},active)
        fun cancel()=client.dispatcher.cancelAll()
    }
    private var next=0L
    private fun request(path:String="",ranges:List<String> = emptyList(),data:JSONObject?=null):JSONObject{
        val url=HttpUrl.Builder().scheme("https").host("sheets.googleapis.com").addPathSegments("v4/spreadsheets")
            .addPathSegment(Publication.target+if(data==null)"" else ":batchUpdate")
        if(ranges.isNotEmpty()){
            url.addPathSegment(path).addQueryParameter("valueRenderOption","UNFORMATTED_VALUE")
            ranges.forEach{url.addQueryParameter("ranges",it)}
        }else if(data==null)url.addQueryParameter("fields","spreadsheetId,properties(title),sheets(properties(sheetId,title))")
        val req=Request.Builder().url(url.build()).header("Authorization","Bearer $token")
        if(data!=null){
            val bytes=data.toString().toByteArray()
            require(bytes.size<=1800000){"单次同步过大，请检查记录长度"}
            req.post(bytes.toRequestBody("application/json; charset=utf-8".toMediaType()))
        }
        while(System.nanoTime()<next){check(active());Thread.sleep(50)}
        next=System.nanoTime()+1_050_000_000L
        val call=client.newCall(req.build())
        check(active())
        return call.execute().use{
            if(!it.isSuccessful)throw HttpProblem(it.code,it.header("Retry-After")?.toLongOrNull()?.coerceIn(1,3600)?:60)
            check(active())
            JSONObject(it.body?.string()?:throw IOException())
        }
    }
    override fun meta()=request()
    override fun read(ranges:List<String>)=ranges.chunked(32).flatMap{page->
        val data=request("values:batchGet",page).getJSONArray("valueRanges")
        check(data.length()==page.size)
        List(data.length()){i->
            val rows=data.getJSONObject(i).optJSONArray("values")?:JSONArray()
            List(rows.length()){rows.getJSONArray(it).list()}
        }
    }
    override fun write(requests:List<JSONObject>){
        request(data=obj("requests" to JSONArray(requests)))
    }
}

internal class Publisher(private val api:SheetsTransport) {
    private val tabs=Publication.tabs
    private val ids=IntArray(tabs.size)
    private fun range(i:Int,a1:String)="'${tabs[i]}'!$a1"
    private fun cells(rows:List<List<Any?>>)=JSONArray(rows.map{row->obj("values" to JSONArray(row.map{v->
        if(v==null)JSONObject() else obj("userEnteredValue" to when(v){
            is Number->obj("numberValue" to v)
            is Boolean->obj("boolValue" to v)
            else->obj("stringValue" to v.toString())
        })
    }))})
    private fun append(i:Int,rows:List<List<Any?>>)=obj("appendCells" to obj("sheetId" to ids[i],"rows" to cells(rows),"fields" to "userEnteredValue"))
    private fun grid(i:Int,first:Int,last:Int,col:Int=0,end:Int=Publication.headers[i].size)=
        obj("sheetId" to ids[i],"startRowIndex" to first,"endRowIndex" to last,"startColumnIndex" to col,"endColumnIndex" to end)
    private fun repeat(i:Int,from:Int,to:Int,value:String)=obj("repeatCell" to obj("range" to grid(i,from,to,2,3),
        "cell" to obj("userEnteredValue" to obj("stringValue" to value)),"fields" to "userEnteredValue"))

    fun initialize(checkEditor:Boolean=false){
        val meta=api.meta()
        check(meta.getString("spreadsheetId")==Publication.target)
        check(meta.getJSONObject("properties").getString("title")=="健身饮食"){"请确认目标文件为健身饮食"}
        val sheets=meta.getJSONArray("sheets").list().map{(it as JSONObject).getJSONObject("properties")}
        val known=sheets.associate{it.getString("title") to it.getInt("sheetId")}
        val present=tabs.indices.filter{tabs[it] in known}
        val occupied=known.values.toMutableSet()
        val requests=mutableListOf<JSONObject>()
        tabs.forEachIndexed{i,title->
            var id=known[title]?:1842090000+i
            if(i in present){ids[i]=id;return@forEachIndexed}
            while(!occupied.add(id))id++
            ids[i]=id
            requests+=obj("addSheet" to obj("properties" to obj("sheetId" to id,"title" to title,
                "gridProperties" to obj("frozenRowCount" to 1,"columnCount" to 26))))
            requests+=append(i,listOf(Publication.headers[i]))
            if(i==7)requests+=append(i,Publication.guide)
            requests+=obj("repeatCell" to obj("range" to grid(i,0,1),"cell" to obj("userEnteredFormat" to obj(
                "backgroundColor" to obj("red" to 0.28,"green" to 0.34,"blue" to 0.46),
                "textFormat" to obj("bold" to true,"foregroundColor" to obj("red" to 1,"green" to 1,"blue" to 1)))),
                "fields" to "userEnteredFormat(backgroundColor,textFormat)"))
            requests+=obj("setBasicFilter" to obj("filter" to obj("range" to obj("sheetId" to id))))
            val wide=when(i){0->3;1->12;6->8;7->1;else->-1}
            for(col in listOf(0,1,wide).distinct().filter{it>=0}){
                requests+=obj("updateDimensionProperties" to obj("range" to obj("sheetId" to id,"dimension" to "COLUMNS","startIndex" to col,"endIndex" to col+1),
                    "properties" to obj("pixelSize" to if(col==wide)520 else if(col==0)130 else 165),"fields" to "pixelSize"))
            }
            if(wide>=0)requests+=obj("repeatCell" to obj("range" to obj("sheetId" to id,"startColumnIndex" to wide,"endColumnIndex" to wide+1),
                "cell" to obj("userEnteredFormat" to obj("wrapStrategy" to "WRAP")),"fields" to "userEnteredFormat.wrapStrategy"))
        }
        fun verify(indices:List<Int>){
            if(indices.isEmpty())return
            val headers=api.read(indices.map{range(it,"A1:Z1")})
            check(indices.indices.all{headers[it].singleOrNull()==Publication.headers[indices[it]]}){"专页表头冲突，已停止写入"}
        }
        verify(present)
        if(requests.isNotEmpty()){
            check(present.isEmpty()){"FitLog 专页缺失，请先恢复原页签"}
            api.write(requests)
            verify(tabs.indices.toList())
        }else if(checkEditor){
            // Verify editor access even if all tabs exist. One atomic batch leaves no range behind.
            val probe=marker(java.util.UUID.randomUUID().toString())
            val id=probe.getJSONObject("addNamedRange").getJSONObject("namedRange").getString("namedRangeId")
            api.write(listOf(probe,obj("deleteNamedRange" to obj("namedRangeId" to id))))
        }
    }

    private fun marker(key:String):JSONObject{
        val name="FL_"+hash(key)
        return obj("addNamedRange" to obj("namedRange" to obj("namedRangeId" to name,"name" to name,"range" to grid(7,0,1,0,1))))
    }
    private fun same(value:Any?,expected:Any?):Boolean=if(value is Number&&expected is Number)
        kotlin.math.abs(value.toDouble()-expected.toDouble())<1e-8 else (value?:"") == (expected?:"")
    private fun verify(actual:List<List<Any?>>,expect:List<List<Any?>>){
        check(actual.size==expect.size&&expect.indices.all{i->expect[i].indices.all{j->same(actual[i].getOrNull(j),expect[i][j])}}){"表格回读不一致，已暂停"}
    }
    // Index rows are 1-based relative to the sheet's zero-based grid, header excluded.
    private fun index()=api.read((0..6).map{range(it,"A2:C")})
    private fun blocks(indices:List<Int>):List<IntRange>{
        val out=mutableListOf<IntRange>()
        for(i in indices){
            val previous=out.lastOrNull()
            if(previous!=null&&previous.last+1==i)out[out.lastIndex]=previous.first..i else out.add(i..i)
        }
        return out
    }
    fun publish(v:SheetsVersion){
        check(hash(v.payload)==v.digest)
        val date=LocalDate.ofEpochDay(v.day).toString()
        val data=JSONArray(v.payload)
        val rows=List(6){tab->data.getJSONArray(tab).list().map{(it as JSONArray).list()}}
        val summary=rows.first().map{listOf(date,v.version)+it}
        val valid=summary[0][2]=="有效"
        val history=summary.mapIndexed{i,row->listOf(date,v.version,"是",v.event,Instant.ofEpochMilli(v.created).toString(),
            v.sequence,v.digest,row[2],row[3],i+1,"FitLog")}
        var keys=index()
        fun positions(i:Int)=keys[i].mapIndexedNotNull{j,r->(j+1).takeIf{r.getOrNull(1)==v.version}}
        fun expected(i:Int,complete:Boolean)=when(i){
            0->summary
            6->history
            else->rows[i].map{listOf(date,v.version,if(complete&&valid)"是" else "否")+it}
        }
        fun readBack(tabsToCheck:List<Int>,complete:Boolean){
            val ranges=tabsToCheck.flatMap{i->blocks(positions(i)).map{i to range(i,"A${it.first+1}:Z${it.last+1}")}}
            val actual=api.read(ranges.map{it.second})
            tabsToCheck.forEach{i->verify(ranges.indices.filter{ranges[it].first==i}.flatMap{actual[it]},expected(i,complete))}
        }
        if(positions(6).isNotEmpty()){readBack((0..6).toList(),true);return}
        // Stage large payloads in inactive rows. A lost receipt is recovered by UUID and prefix check.
        val pending=mutableListOf<Pair<Int,List<List<Any?>>>>()
        for(i in 1..5){
            val all=expected(i,false)
            val existing=positions(i)
            if(existing.isNotEmpty())verify(api.read(blocks(existing).map{range(i,"A${it.first+1}:Z${it.last+1}")}).flatten(),all.take(existing.size))
            all.drop(existing.size).chunked(120).forEach{pending+=i to it}
        }
        if(pending.isNotEmpty()){
            var batch=mutableListOf<JSONObject>()
            var bytes=0
            var group=mutableListOf<String>()
            fun flush(){
                if(batch.isEmpty())return
                api.write(batch+marker(v.version+"|"+group.joinToString()))
                group.clear();bytes=0;batch.clear()
            }
            pending.forEach{(i,part)->
                val req=append(i,part)
                val len=req.toString().toByteArray().size
                if(bytes+len>1400000)flush()
                bytes+=len;batch+=req;group+="$i:"+hash(req.toString())
            }
            flush()
        }
        keys=index()
        readBack((1..5).toList(),false)
        val commit=mutableListOf<JSONObject>()
        for(i in 1..6){
            val active=keys[i].mapIndexedNotNull{j,r->(j+1).takeIf{r.firstOrNull()==date&&r.getOrNull(2)=="是"}}
            blocks(active).forEach{commit+=repeat(i,it.first,it.last+1,"否")}
            if(i<6&&valid)blocks(positions(i)).forEach{commit+=repeat(i,it.first,it.last+1,"是")}
        }
        // Only the derived daily view is replaced. The version log and detail data are append-only.
        val old=keys[0].mapIndexedNotNull{j,r->(j+1).takeIf{r.firstOrNull()==date}}
        blocks(old).reversed().forEach{commit+=obj("deleteDimension" to obj("range" to obj("sheetId" to ids[0],"dimension" to "ROWS",
            "startIndex" to it.first,"endIndex" to it.last+1)))}
        commit+=append(0,summary)
        commit+=append(6,history)
        commit+=marker(v.version)
        api.write(commit)
        keys=index()
        readBack((0..6).toList(),true)
    }
}
