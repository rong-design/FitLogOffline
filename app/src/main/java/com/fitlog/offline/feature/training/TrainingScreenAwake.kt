package com.fitlog.offline.feature.training

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal class TrainingAwakeLease(private val window:Window,private val lifecycle:Lifecycle):AutoCloseable {
    private val flag=WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
    private val original=window.attributes.flags and flag!=0
    private val observer=LifecycleEventObserver{_,_->refresh()}
    init{lifecycle.addObserver(observer);refresh()}
    private fun refresh(){if(original||lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))window.addFlags(flag)else window.clearFlags(flag)}
    override fun close(){lifecycle.removeObserver(observer);if(original)window.addFlags(flag)else window.clearFlags(flag)}
}

private fun Context.activity():Activity?=when(this){is Activity->this;is ContextWrapper->baseContext.activity();else->null}

@Composable internal fun TrainingScreenAwake(enabled:Boolean){
    val window=LocalContext.current.activity()?.window
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(window,lifecycle,enabled){
        val lease=if(enabled&&window!=null)TrainingAwakeLease(window,lifecycle)else null
        onDispose{lease?.close()}
    }
}
