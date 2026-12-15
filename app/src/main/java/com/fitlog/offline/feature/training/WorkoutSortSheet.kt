@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.fitlog.offline.feature.training

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable internal fun WorkoutSortSheet(groups:List<ExerciseDisplayGroup>,busy:Boolean,error:String?,onClose:()->Unit,onRetry:(()->Unit)?=null,onMove:(List<List<Long>>,List<List<Long>>)->Unit){
    val latestGroups by rememberUpdatedState(groups)
    val authoritative=groups.map{it.members.map{member->member.id}}
    var draft by remember{mutableStateOf(groups)}
    var baseline by remember{mutableStateOf(authoritative)}
    var dragging by remember{mutableStateOf<String?>(null)}
    var pointerY by remember{mutableFloatStateOf(0f)}
    val list=rememberLazyListState()
    val edge=with(LocalDensity.current){48.dp.toPx()}
    val currentCommit by rememberUpdatedState(onMove)
    LaunchedEffect(groups,busy,error){if(dragging==null&&!busy){draft=groups;baseline=authoritative}}
    fun moveAcrossPointer(){
        val key=dragging?:return
        val item=list.layoutInfo.visibleItemsInfo.firstOrNull{pointerY>=it.offset&&pointerY<it.offset+it.size}?:return
        val from=draft.indexOfFirst{it.key==key};val to=draft.indexOfFirst{it.key==item.key}
        if(from>=0&&to>=0&&from!=to)draft=draft.toMutableList().apply{add(to,removeAt(from))}
    }
    LaunchedEffect(dragging){
        while(isActive&&dragging!=null){
            val info=list.layoutInfo
            val delta=when {pointerY<info.viewportStartOffset+edge->-12f;pointerY>info.viewportEndOffset-edge->12f;else->0f}
            if(delta!=0f){list.scrollBy(delta);moveAcrossPointer()}
            delay(16)
        }
    }
    fun commit(){val target=draft.map{it.members.map{member->member.id}};dragging=null;if(target!=baseline)currentCommit(baseline,target)}
    fun move(index:Int,delta:Int){if(busy||dragging!=null)return;val to=index+delta;if(to !in draft.indices)return;baseline=authoritative;draft=draft.toMutableList().apply{add(to,removeAt(index))};commit()}
    ModalBottomSheet(onDismissRequest={if(!busy)onClose()},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){Text("调整动作顺序",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge);IconButton(onClose,enabled=!busy){Icon(Icons.Default.Close,"关闭排序")}}
            Text("长按拖柄调整顺序；超级组整体移动",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let{Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)}
            onRetry?.let{TextButton(it){Text("重试未保存操作")}}
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=480.dp).testTag("workout-sort-list"),state=list,contentPadding=PaddingValues(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                itemsIndexed(draft,key={_,unit->unit.key}){index,unit->
                    Surface(shape=MaterialTheme.shapes.medium,color=if(dragging==unit.key)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow){
                        Row(Modifier.fillMaxWidth().padding(4.dp).testTag("sort-unit-${unit.key}"),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(48.dp).testTag("sort-handle-${unit.key}").pointerInput(unit.key,busy){
                                if(!busy)detectDragGesturesAfterLongPress(onDragStart={_->
                                    val visible=list.layoutInfo.visibleItemsInfo.firstOrNull{it.key==unit.key}
                                    baseline=latestGroups.map{it.members.map{member->member.id}};dragging=unit.key;pointerY=(visible?.offset?:0)+(visible?.size?:48)/2f
                                },onDrag={change,amount->change.consume();pointerY+=amount.y;moveAcrossPointer()},onDragEnd={commit()},onDragCancel={dragging=null;draft=latestGroups})
                            },contentAlignment=Alignment.Center){Icon(Icons.Default.DragHandle,"拖动${unit.members.joinToString("＋"){it.exerciseNameSnapshot}}")}
                            Column(Modifier.weight(1f).padding(vertical=8.dp)){
                                Text("${index+1}${if(unit.members.size>1)" · 超级组" else ""}",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                                unit.members.forEach{Text(it.exerciseNameSnapshot,style=MaterialTheme.typography.bodyMedium)}
                            }
                            IconButton({move(index,-1)},enabled=!busy&&dragging==null&&index>0){Icon(Icons.Default.KeyboardArrowUp,"上移${index+1}")}
                            IconButton({move(index,1)},enabled=!busy&&dragging==null&&index<draft.lastIndex){Icon(Icons.Default.KeyboardArrowDown,"下移${index+1}")}
                        }
                    }
                }
            }
        }
    }
}
