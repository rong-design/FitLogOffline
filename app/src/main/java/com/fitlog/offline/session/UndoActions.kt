package com.fitlog.offline.session

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope

@Composable internal fun SessionUndoActions(history:SessionUndoHistory,scope:CoroutineScope) {
    val status by history.state.collectAsState()
    var showError by remember{mutableStateOf(false)}
    IconButton({history.requestUndo(scope)},enabled=status.undoCount>0&&!status.busy){Icon(Icons.AutoMirrored.Filled.Undo,"撤销")}
    IconButton({history.requestRedo(scope)},enabled=status.redoCount>0&&!status.busy){Icon(Icons.AutoMirrored.Filled.Redo,"反撤销")}
    if(status.error!=null)IconButton({showError=true}){Icon(Icons.Default.ErrorOutline,"撤销操作失败",tint=MaterialTheme.colorScheme.error)}
    if(showError)AlertDialog(onDismissRequest={showError=false},title={Text("操作未完成")},text={Text(status.error?:"可重新尝试撤销或重做")},confirmButton={TextButton({showError=false}){Text("关闭")}})
}
