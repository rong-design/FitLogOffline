package com.fitlog.offline.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitlog.offline.settings.UserSettings

@Composable fun FitLogTheme(settings:UserSettings,content:@Composable ()->Unit){
    val dark=when(settings.theme){"浅色"->false;"跟随系统"->isSystemInDarkTheme();else->true}
    val accent=when(settings.skin){"运动仪表盘"->if(dark)0xFFD5F58B else 0xFF496800;"轻盈生活记录"->if(dark)0xFFEDBC9C else 0xFF825138;else->if(dark)0xFFC5CCDF else 0xFF485675}
    val colors=if(dark)darkColorScheme(primary=Color(accent),onPrimary=Color(0xFF182130),secondary=Color(0xFFABB8CE),background=Color(0xFF0D1015),surface=Color(0xFF11151C),surfaceContainer=Color(0xFF181D26),surfaceContainerHigh=Color(0xFF222935),surfaceContainerHighest=Color(0xFF2B3341),outline=Color(0xFF657084),outlineVariant=Color(0xFF303948))else lightColorScheme(primary=Color(accent),secondary=Color(0xFF626F80),background=Color(0xFFF6F5F2),surface=Color(0xFFFCFBF8),surfaceContainer=Color(0xFFF0EFEB),surfaceContainerHigh=Color(0xFFEAE9E4),surfaceContainerHighest=Color(0xFFE3E3DD),outline=Color(0xFF777C84),outlineVariant=Color(0xFFD2D5DA))
    val type=Typography(headlineLarge=TextStyle(fontSize=34.sp,lineHeight=42.sp,fontWeight=FontWeight.SemiBold,letterSpacing=(-.6).sp),headlineMedium=TextStyle(fontSize=28.sp,lineHeight=36.sp,fontWeight=FontWeight.SemiBold),titleLarge=TextStyle(fontSize=22.sp,lineHeight=30.sp,fontWeight=FontWeight.SemiBold),titleMedium=TextStyle(fontSize=16.sp,lineHeight=24.sp,fontWeight=FontWeight.Medium))
    MaterialTheme(colorScheme=colors,typography=type,shapes=Shapes(small=RoundedCornerShape(10.dp),medium=RoundedCornerShape(18.dp),large=RoundedCornerShape(24.dp)),content=content)
}
