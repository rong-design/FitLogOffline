package com.fitlog.offline.ui

import android.content.*
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.*
import kotlinx.coroutines.delay

@Composable fun todayEpoch():Long{
    var date by remember{mutableLongStateOf(LocalDate.now().toEpochDay())}
    LifecycleResumeEffect(Unit){
        date=LocalDate.now().toEpochDay()
        onPauseOrDispose{}
    }
    LaunchedEffect(Unit){
        while(true){
            val now=ZonedDateTime.now()
            date=now.toLocalDate().toEpochDay()
            delay(Duration.between(now,now.toLocalDate().plusDays(1).atStartOfDay(now.zone)).toMillis().coerceIn(1000,60000))
        }
    }
    return date
}

@Composable fun DateSelection(day:Long,onDismiss:()->Unit,title:String="选择日期",onPick:(Long)->Unit){
    var raw by remember(day){mutableStateOf(LocalDate.ofEpochDay(day).toString())}
    val value=runCatching{LocalDate.parse(raw).toEpochDay()}.getOrNull()
    AlertDialog(onDismissRequest=onDismiss,title={Text(title)},text={Column{
        OutlinedTextField(raw,{raw=it},singleLine=true,label={Text("YYYY-MM-DD")},isError=value==null)
        TextButton({onPick(LocalDate.now().toEpochDay())}){Text("回到今天")}
    }},confirmButton={TextButton({value?.let(onPick)},enabled=value!=null){Text("确定")}},dismissButton={TextButton(onDismiss){Text("取消")}})
}
fun copyReport(context:Context,content:String){
    val clip=ClipData.newPlainText("训练·饮食",content)
    clip.description.extras=android.os.PersistableBundle().apply{putBoolean("android.content.extra.IS_SENSITIVE",true)}
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
