package com.fitlog.offline

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.feature.analytics.AnalyticsFeature
import com.fitlog.offline.feature.body.BodyFeature
import com.fitlog.offline.feature.dashboard.DashboardFeature
import com.fitlog.offline.feature.nutrition.NutritionFeature
import com.fitlog.offline.feature.settings.SettingsFeature
import com.fitlog.offline.feature.training.TrainingFeature
import com.fitlog.offline.settings.SettingsRepository
import com.fitlog.offline.settings.UserSettings

class MainActivity:ComponentActivity(){
    internal var openTrainingRequest by mutableIntStateOf(0)
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);if(intent?.action=="com.fitlog.offline.OPEN_TRAINING")openTrainingRequest++;val app=application as FitLogApplication;setContent{FitLogRoot(app)}}
    override fun onNewIntent(intent:android.content.Intent){super.onNewIntent(intent);setIntent(intent);if(intent.action=="com.fitlog.offline.OPEN_TRAINING")openTrainingRequest++}
}

private enum class Tab(val label:String){HOME("首页"),TRAINING("训练"),FOOD("饮食"),BODY("身体"),ANALYTICS("分析"),SETTINGS("设置")}

@Composable private fun FitLogRoot(app:FitLogApplication){
    val seed by app.seedState.collectAsStateWithLifecycle()
    val settings by remember{SettingsRepository(app).settings}.collectAsStateWithLifecycle(UserSettings())
    com.fitlog.offline.ui.FitLogTheme(settings){when(val s=seed){SeedState.Loading->Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally){CircularProgressIndicator();Text("正在初始化离线数据…",Modifier.padding(16.dp))}};is SeedState.Error->Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text(s.message,color=MaterialTheme.colorScheme.error)};SeedState.Ready->AppScaffold(app)}}
}

@Composable private fun AppScaffold(app:FitLogApplication){
    var tab by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf(Tab.HOME)};var returnTab by androidx.compose.runtime.saveable.rememberSaveable{mutableStateOf(Tab.HOME)}
    val activity=LocalActivity.current as? MainActivity
    LaunchedEffect(activity?.openTrainingRequest){if((activity?.openTrainingRequest?:0)>0)tab=Tab.TRAINING}
    val pageState=androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    fun openSettings(){returnTab=if(tab==Tab.SETTINGS)Tab.HOME else tab;tab=Tab.SETTINGS}
    Scaffold(bottomBar={NavigationBar{listOf(Tab.HOME,Tab.TRAINING,Tab.FOOD,Tab.BODY,Tab.ANALYTICS).forEach{t->NavigationBarItem(selected=(if(tab==Tab.SETTINGS)returnTab else tab)==t,onClick={tab=t},icon={Icon(when(t){Tab.HOME->Icons.Default.Home;Tab.TRAINING->Icons.Default.FitnessCenter;Tab.FOOD->Icons.Default.Restaurant;Tab.BODY->Icons.Default.MonitorWeight;Tab.ANALYTICS->Icons.AutoMirrored.Filled.ShowChart;else->Icons.Default.Home},t.label)},label={Text(t.label)})}}}){padding->Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).testTag("page-viewport")){val page:@Composable ()->Unit={when(tab){Tab.HOME->DashboardFeature(app,{tab=Tab.TRAINING},{tab=Tab.FOOD},{tab=Tab.BODY},::openSettings);Tab.TRAINING->TrainingFeature(app);Tab.FOOD->NutritionFeature(app);Tab.BODY->BodyFeature(app);Tab.ANALYTICS->AnalyticsFeature(app,::openSettings);Tab.SETTINGS->SettingsFeature(app){tab=returnTab}}};if(tab==Tab.BODY)page()else pageState.SaveableStateProvider(tab.name){page()}}}
}
