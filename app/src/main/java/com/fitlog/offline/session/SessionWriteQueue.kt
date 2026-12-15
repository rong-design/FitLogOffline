package com.fitlog.offline.session

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Serial, awaitable application-session writes with retained failures and explicit retry. */
class SessionWriteQueue(scope:CoroutineScope,dispatcher:CoroutineDispatcher=Dispatchers.IO) {
    private data class Command(val action:suspend ()->Unit,val barrier:CompletableDeferred<Unit>?=null,val retry:Boolean=false)
    private val commands=Channel<Command>(Channel.UNLIMITED,onUndeliveredElement={it.barrier?.cancel()})
    private data class Failure(val action:suspend ()->Unit,val validation:Boolean)
    private val failures=mutableListOf<Failure>()
    private val _pending=MutableStateFlow(0)
    private val _error=MutableStateFlow<String?>(null)
    val pending=_pending.asStateFlow()
    val error=_error.asStateFlow()
    private val worker=scope.launch(dispatcher) {
        for(command in commands) {
            try {
                if(command.retry) {
                    while(failures.isNotEmpty()) { failures.first().action.invoke();failures.removeAt(0) }
                    _error.value=null
                } else if(command.barrier==null) {
                    // Input corrections must remain usable after a validation error. Storage
                    // failures retain strict write order until retry succeeds.
                    if(failures.isNotEmpty())failures+=Failure(command.action,false) else {command.action();_error.value=null}
                }
                command.barrier?.let{check(failures.isEmpty()){_error.value?:"仍有未保存操作，请重试"};it.complete(Unit)}
            }catch(cancelled:CancellationException){command.barrier?.cancel(cancelled);throw cancelled}
            catch(error:Exception){
                if(command.barrier==null&&!command.retry&&error !is IllegalArgumentException)failures+=Failure(command.action,false)
                _error.value=error.message?:"保存失败，请重试"
                command.barrier?.completeExceptionally(error)
            }finally{_pending.update{(it-1).coerceAtLeast(0)}}
        }
    }.also{job->job.invokeOnCompletion{commands.cancel();_pending.value=0}}

    fun submit(action:suspend ()->Unit) {
        check(worker.isActive){"保存队列已关闭"}
        _pending.update{it+1}
        if(commands.trySend(Command(action)).isFailure){_pending.update{(it-1).coerceAtLeast(0)};error("保存队列已关闭")}
    }
    suspend fun flush() {
        check(worker.isActive){"保存队列已关闭"}
        val barrier=CompletableDeferred<Unit>()
        _pending.update{it+1}
        commands.send(Command({},barrier));barrier.await()
    }
    fun retry() {
        check(worker.isActive){"保存队列已关闭"}
        _pending.update{it+1}
        if(commands.trySend(Command({},retry=true)).isFailure){_pending.update{(it-1).coerceAtLeast(0)};error("保存队列已关闭")}
    }
    fun close(){commands.cancel();worker.cancel()}
}

class SessionWriteStore(private val scope:CoroutineScope) {
    private val queues=mutableMapOf<String,SessionWriteQueue>()
    @Synchronized fun queue(feature:String)=queues.getOrPut(feature){SessionWriteQueue(scope)}
    suspend fun flushAll(){val snapshot=synchronized(this){queues.values.toList()};snapshot.forEach{it.flush()}}
    @Synchronized fun clearAll(){queues.values.forEach{it.close()};queues.clear()}
}
