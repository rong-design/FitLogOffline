package com.fitlog.offline.session

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LocalOperationState(val label:String="",val busy:Boolean=false,val error:String?=null,val succeededAt:Long?=null)

/** File operations outlive a settings page. A failed action is retained for explicit retry. */
class LocalDataOperations(private val scope:CoroutineScope){
    private val _state=MutableStateFlow(LocalOperationState())
    val state=_state.asStateFlow()
    private var task:Job?=null
    @Volatile private var retryAction:(suspend ()->Unit)?=null
    @Synchronized fun run(label:String,action:suspend ()->Unit):Boolean {
        if(_state.value.busy||!scope.isActive)return false
        retryAction=action
        _state.value=LocalOperationState(label,busy=true)
        task=scope.launch(Dispatchers.IO){
            try{action();retryAction=null;_state.value=LocalOperationState(label,succeededAt=System.currentTimeMillis())}
            catch(cancelled:CancellationException){_state.value=LocalOperationState(label,error="操作已中断");throw cancelled}
            catch(error:Exception){_state.value=LocalOperationState(label,error=error.message?:"操作失败，请重试")}
        }
        return true
    }
    @Synchronized fun retry(){retryAction?.let{run(_state.value.label,it)}}
}
