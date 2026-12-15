package com.fitlog.offline.feature.training

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun NotificationOptIn(onEnabled:()->Unit,content:@Composable (()->Unit)->Unit){
    val context=LocalContext.current
    var explain by remember{mutableStateOf(false)}
    var blocked by remember{mutableStateOf(false)}
    val latest by rememberUpdatedState(onEnabled)
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {granted->
        if(granted&&TrainingNotifications.canPost(context))latest()else blocked=true
    }
    content {explain=true}
    if(explain)AlertDialog(onDismissRequest={explain=false},title={Text("锁屏训练记录")},text={Text("通知将显示动作、重量、次数与组间歇，并允许在锁屏上完成训练组。展开可调整数值和切换复杂组项目。\n\n请允许通知及锁屏显示内容；手机系统可能要求先展开通知。")},confirmButton={TextButton({
        explain=false
        when {
            TrainingNotifications.canPost(context)->latest()
            Build.VERSION.SDK_INT>=33&&ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED->permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else->blocked=true
        }
    }){Text("开启／恢复")}},dismissButton={TextButton({explain=false}){Text("取消")}})
    if(blocked)AlertDialog(onDismissRequest={blocked=false},title={Text("尚未允许训练通知")},text={Text("请在系统中允许本应用通知，开启“训练记录控制”频道及锁屏显示内容。未授权时不会开启锁屏记录。")},confirmButton={TextButton({blocked=false;context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))}){Text("通知设置")}},dismissButton={TextButton({blocked=false}){Text("关闭")}})
}

@Composable internal fun TrainingNotificationSwitch(enabled:Boolean,onChange:(Boolean)->Unit){
    NotificationOptIn(onEnabled={onChange(true)}) {enable->
        ListItem(headlineContent={Text("锁屏训练记录")},supportingContent={Text("收起可完成，展开可调整；仅用于进行中的训练")},trailingContent={Switch(enabled,{if(it)enable()else onChange(false)},Modifier.testTag("setting-锁屏训练记录"))})
    }
}

@Composable internal fun TrainingNotificationEntry(app:FitLogApplication,workoutId:Long,enabled:Boolean){
    LaunchedEffect(workoutId,enabled){if(enabled)withContext(Dispatchers.IO){app.trainingNotifications.enter(workoutId)}}
    NotificationOptIn(onEnabled={
        // Keep activation and its setting write in order with settings edited elsewhere.
        app.writeStore.queue("settings").submit {
            val repo=SettingsRepository(app)
            repo.update(repo.settings.first().copy(trainingLockScreenEnabled=true))
            app.trainingNotifications.enter(workoutId,force=true)
        }
    }) {enable->IconButton(enable){Icon(Icons.Default.Notifications,"锁屏记录")}}
}
