package com.fitlog.offline.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SessionUndoEntry(val undo:suspend ()->Unit,val redo:suspend ()->Unit,val label:String="操作")
data class UndoStatus(val undoCount:Int=0,val redoCount:Int=0,val busy:Boolean=false,val error:String?=null)

/** Application-session metadata only. Record snapshots themselves remain in Room. */
class SessionUndoHistory(private val capacity:Int=100,private val ownerScope:CoroutineScope?=null) {
    init {require(capacity>0)}
    private val lock=Any()
    private val operation=Mutex()
    private val undoStack=mutableListOf<SessionUndoEntry>()
    private val redoStack=mutableListOf<SessionUndoEntry>()
    private val deferred=mutableListOf<SessionUndoEntry>()
    private var epoch=0L
    private val _state=MutableStateFlow(UndoStatus())
    val state=_state.asStateFlow()
    private fun publish(busy:Boolean=_state.value.busy,error:String?=_state.value.error) {
        _state.value=UndoStatus(undoStack.size,redoStack.size,busy,error)
    }
    private fun append(entry:SessionUndoEntry) {
        undoStack+=entry
        while(undoStack.size>capacity)undoStack.removeAt(0)
        redoStack.clear()
    }
    fun record(entry:SessionUndoEntry)=synchronized(lock) {
        if(_state.value.busy)deferred+=entry else append(entry)
        publish(error=null)
    }
    fun requestUndo(fallback:CoroutineScope) { (ownerScope?:fallback).launch{undo()} }
    fun requestRedo(fallback:CoroutineScope) { (ownerScope?:fallback).launch{redo()} }
    suspend fun undo():Boolean=move(false)
    suspend fun redo():Boolean=move(true)
    private suspend fun move(redo:Boolean):Boolean=operation.withLock {
        val source=if(redo)redoStack else undoStack
        val target=if(redo)undoStack else redoStack
        val captured=synchronized(lock){
            source.lastOrNull()?.let{publish(busy=true,error=null);epoch to it}
        }?:return@withLock true
        var message:String?=null
        try {
            if(redo)captured.second.redo()else captured.second.undo()
            synchronized(lock){if(epoch==captured.first){source.removeAt(source.lastIndex);target+=captured.second}}
            true
        }catch(cancelled:CancellationException){throw cancelled}
        catch(error:Exception){message=error.message?:"操作失败，请重试";false}
        finally {
            synchronized(lock){
                deferred.forEach{append(it)};deferred.clear()
                publish(busy=false,error=message)
            }
        }
    }
    fun clear()=synchronized(lock){epoch++;undoStack.clear();redoStack.clear();deferred.clear();publish(error=null)}
}

class SessionUndoStore(private val scope:CoroutineScope?=null) {
    private val histories=mutableMapOf<String,SessionUndoHistory>()
    @Synchronized fun history(feature:String)=histories.getOrPut(feature){SessionUndoHistory(ownerScope=scope)}
    @Synchronized fun clearAll(){histories.values.forEach{it.clear()}}
}
