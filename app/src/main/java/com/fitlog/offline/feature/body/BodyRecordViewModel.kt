package com.fitlog.offline.feature.body

import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.CreationExtras
import com.fitlog.offline.data.*
import com.fitlog.offline.domain.*
import com.fitlog.offline.session.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
internal class BodyRecordViewModel(
    private val repository:FitLogRepository,
    private val writer:SessionWriteQueue,
    val undo:SessionUndoHistory,
    private val saved:SavedStateHandle=SavedStateHandle()
):ViewModel() {
    val day=saved.getStateFlow("body.day",LocalDate.now().toEpochDay())
    val raw=saved.getStateFlow<Map<String,String>>("body.raw",emptyMap())
    val errors=saved.getStateFlow<Map<String,String>>("body.errors",emptyMap())
    private val bodyLimit=saved.getStateFlow("body.limit",100)
    private val recoveryLimit=saved.getStateFlow("recovery.limit",100)
    val body=day.flatMapLatest{repository.dao.bodyDay(it)}.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),null)
    val recovery=day.flatMapLatest{repository.dao.recoveryDay(it)}.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),null)
    val bodyHistory=bodyLimit.flatMapLatest{repository.dao.recentBodies(it)}.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),emptyList())
    val recoveryHistory=recoveryLimit.flatMapLatest{repository.dao.recentRecoveries(it)}.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),emptyList())
    val pending=writer.pending
    val failure=writer.error
    fun followToday(today:Long){
        val previous=saved.get<Long>("body.today")?:today
        if(day.value==previous&&previous!=today)setDay(today)
        saved["body.today"]=today
    }
    fun setDay(value:Long){saved["body.day"]=value}
    fun moreBodies(){saved["body.limit"]=(bodyLimit.value.toLong()+100).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}
    fun moreRecoveries(){saved["recovery.limit"]=(recoveryLimit.value.toLong()+100).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}
    fun hasMoreBodies(size:Int)=size>=bodyLimit.value
    fun hasMoreRecoveries(size:Int)=size>=recoveryLimit.value
    fun beginEntry(prefix:String,token:String) {
        if(saved.get<String>("$prefix.token")==token)return
        saved["$prefix.token"]=token
        saved["body.raw"]=raw.value.filterKeys{!it.startsWith("$prefix.")}
        saved["body.errors"]=errors.value.filterKeys{!it.startsWith("$prefix.")}
    }
    private fun input(key:String,value:String,remember:Boolean) {
        if(remember)saved["body.raw"]=raw.value+(key to value)
        saved["body.errors"]=errors.value-key
    }
    private fun invalid(key:String,message:String){saved["body.errors"]=errors.value+(key to message)}
    fun retry()=writer.retry()
    suspend fun flush()=writer.flush()

    fun bodyNumber(day:Long,field:BodyMetric,text:String,weightUnit:String,lengthUnit:String,quick:Boolean=true) {
        val key=if(quick)"b.${field.name}" else "hb.$day.${field.name}"
        input(key,text,quick)
        if(text.isBlank())return
        val number=text.toDoubleOrNull()
        val value=number?.let{when(field){
            BodyMetric.WEIGHT,BodyMetric.MUSCLE->UnitConversions.weightToKg(it,weightUnit)
            BodyMetric.FAT->it
            else->UnitConversions.lengthToCm(it,lengthUnit)
        }}
        if(value==null||!value.isFinite()||value !in field.min..field.max){invalid(key,"${field.label}数值无效或超出范围");return}
        writer.submit{remember(repository.patchBody(day,BodyPatch(mapOf(field to value))),key)}
    }
    fun clearBody(day:Long,field:BodyMetric,quick:Boolean=true) {
        require(field!=BodyMetric.WEIGHT)
        input(if(quick)"b.${field.name}" else "hb.$day.${field.name}","",quick)
        writer.submit{remember(repository.patchBody(day,BodyPatch(mapOf(field to null))))}
    }
    fun bodyNotes(day:Long,text:String,quick:Boolean=true) {
        input(if(quick)"b.notes" else "hb.$day.notes",text,quick)
        if(text.isNotBlank())writer.submit{remember(repository.patchBody(day,BodyPatch(notes=text.trim())))}
    }
    fun clearBodyNotes(day:Long,quick:Boolean=true){input(if(quick)"b.notes" else "hb.$day.notes","",quick);writer.submit{remember(repository.patchBody(day,BodyPatch(notes="")))}}

    fun recoveryNumber(day:Long,field:RecoveryMetric,text:String,quick:Boolean=true) {
        val key=if(quick)"r.${field.name}" else "hr.$day.${field.name}"
        input(key,text,quick)
        if(text.isBlank())return
        val value=text.toDoubleOrNull()
        if(value==null||!value.isFinite()||value !in field.min..field.max||(field==RecoveryMetric.HEART_RATE&&value%1.0!=0.0)) {
            invalid(key,"${field.label}数值无效或超出范围");return
        }
        writer.submit{remember(repository.patchRecovery(day,RecoveryPatch(mapOf(field to value))),key)}
    }
    fun clearRecovery(day:Long,field:RecoveryMetric,quick:Boolean=true){input(if(quick)"r.${field.name}" else "hr.$day.${field.name}","",quick);writer.submit{remember(repository.patchRecovery(day,RecoveryPatch(mapOf(field to null))))}}
    fun score(day:Long,field:RecoveryScore,value:Int?,quick:Boolean=true) {
        if(quick)input("r.${field.name}",value?.toString().orEmpty(),true)
        writer.submit{remember(repository.patchRecovery(day,RecoveryPatch(scores=mapOf(field to value))))}
    }
    fun recoveryNotes(day:Long,text:String,quick:Boolean=true) {
        input(if(quick)"r.notes" else "hr.$day.notes",text,quick)
        if(text.isNotBlank())writer.submit{remember(repository.patchRecovery(day,RecoveryPatch(notes=text.trim())))}
    }
    fun clearRecoveryNotes(day:Long,quick:Boolean=true){input(if(quick)"r.notes" else "hr.$day.notes","",quick);writer.submit{remember(repository.patchRecovery(day,RecoveryPatch(notes="")))}}
    fun deleteBody(day:Long)=writer.submit{remember(repository.deleteBody(day))}
    fun deleteRecovery(day:Long)=writer.submit{remember(repository.deleteRecovery(day))}

    private class Batch<T>(val key:String?,val day:Long,val before:T?,var after:T?,var time:Long)
    private var bodyBatch:Batch<BodyRecordEntity>?=null
    private var recoveryBatch:Batch<RecoveryRecordEntity>?=null
    private fun resetBatch(){bodyBatch=null;recoveryBatch=null}
    private fun remember(change:BodyRecordChange,key:String?=null) {
        if(change.before==change.after)return
        val now=android.os.SystemClock.elapsedRealtime()
        val old=bodyBatch
        if(key!=null&&old!=null&&old.key==key&&old.day==change.day&&old.after==change.before&&now-old.time<3000){
            old.after=change.after;old.time=now;return
        }
        resetBatch()
        val batch=Batch(key,change.day,change.before,change.after,now)
        bodyBatch=batch
        undo.record(SessionUndoEntry(
            {repository.restoreBody(change.day,batch.after,batch.before)},
            {repository.restoreBody(change.day,batch.before,batch.after)},"身体记录"))
    }
    private fun remember(change:RecoveryRecordChange,key:String?=null) {
        if(change.before==change.after)return
        val now=android.os.SystemClock.elapsedRealtime()
        val old=recoveryBatch
        if(key!=null&&old!=null&&old.key==key&&old.day==change.day&&old.after==change.before&&now-old.time<3000){
            old.after=change.after;old.time=now;return
        }
        resetBatch()
        val batch=Batch(key,change.day,change.before,change.after,now)
        recoveryBatch=batch
        undo.record(SessionUndoEntry(
            {repository.restoreRecovery(change.day,batch.after,batch.before)},
            {repository.restoreRecovery(change.day,batch.before,batch.after)},"恢复记录"))
    }
    private suspend fun clearUnchangedDrafts(captured:Map<String,String>)=withContext(Dispatchers.Main) {
        saved["body.raw"]=raw.value.filter{(key,value)->captured[key]!=value}
        saved["body.errors"]=errors.value.filterKeys{it !in captured}
    }
    fun undo(){val captured=raw.value.toMap();writer.submit{resetBatch();if(undo.undo())clearUnchangedDrafts(captured)}}
    fun redo(){val captured=raw.value.toMap();writer.submit{resetBatch();if(undo.redo())clearUnchangedDrafts(captured)}}

    class Factory(private val repo:FitLogRepository,private val queue:SessionWriteQueue,private val undo:SessionUndoHistory):ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T:ViewModel> create(modelClass:Class<T>):T=BodyRecordViewModel(repo,queue,undo) as T
        @Suppress("UNCHECKED_CAST")
        override fun <T:ViewModel> create(modelClass:Class<T>,extras:CreationExtras):T=BodyRecordViewModel(repo,queue,undo,extras.createSavedStateHandle()) as T
    }
}
