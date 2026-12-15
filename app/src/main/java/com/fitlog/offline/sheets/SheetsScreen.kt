package com.fitlog.offline.sheets

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitlog.offline.FitLogApplication
import com.fitlog.offline.data.SheetsLink
import com.fitlog.offline.ui.PageHeader
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import java.time.*
import java.time.format.DateTimeFormatter

private fun stamp(ms:Long)=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))

private data class LoadedLink(val link:SheetsLink?)
private const val CONNECT="连接 Google 表格"
private const val SETUP="首次连接说明"

@Composable internal fun SheetsScreen(app:FitLogApplication,back:()->Unit){
    BackHandler(onBack=back)
    val dao=app.database.dao()
    val loaded by remember(dao){dao.watchLink().map{LoadedLink(it)}}.collectAsStateWithLifecycle(null)
    val pending by remember(dao){dao.pendingVersions()}.collectAsStateWithLifecycle(0)
    val rows by remember(dao){dao.versionHistory()}.collectAsStateWithLifecycle(emptyList())
    val jobs=app.sheets
    val scope=rememberCoroutineScope()
    var dialog by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var setup by remember{mutableStateOf(false)}
    var message by rememberSaveable{mutableStateOf("")}
    var failed by rememberSaveable{mutableStateOf(false)}
    var from by remember{mutableStateOf(LocalDate.now().minusDays(6).toString())}
    var to by remember{mutableStateOf(LocalDate.now().toString())}
    fun fail(reason:String){
        busy=false
        failed=true
        message=reason
    }
    fun task(action:suspend ()->String){
        busy=true
        failed=false
        message=""
        scope.launch{
            try{message=withContext(Dispatchers.IO){action()}}
            catch(e:CancellationException){throw e}
            catch(e:Exception){fail(if(e is VaultFailure)connectionFailure(e) else "操作未完成，请检查本机保存状态后重试。")}
            finally{busy=false}
        }
    }
    val config=loaded?.link
    val needsGrant=config==null||config.pausedForAuth||config.credentialId==null
    val enabled=config?.enabled==true&&!needsGrant
    var email by remember(config?.epoch){mutableStateOf<String?>(null)}
    LaunchedEffect(config?.epoch){
        email=config?.let{jobs.accountEmail(it)}
    }
    if(setup){
        AccountSetup(app,pending,close={setup=false},success={
            setup=false
            failed=false
            message="已核验编辑权限，后续保存将自动同步"
        })
        return
    }
    val status=when{
        loaded==null->"正在读取连接状态…"
        config==null->NO_LINK
        needsGrant->config.problem.ifBlank{"请重新配置服务账号，上传已暂停。"}
        !enabled->"已暂停"
        config.problem.isNotEmpty()->config.problem
        pending>0->"等待同步"
        config.lastSuccess==null->"已连接"
        else->"已核验"
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{PageHeader("Google Sheets 同步"){IconButton(back){Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回")}}}
        item{Card(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Icon(Icons.Default.TableChart,null,tint=MaterialTheme.colorScheme.primary)
                Text(if(!Publication.configured)"未配置目标表格" else if(config==null)"预设目标 · 健身饮食" else "健身饮食",Modifier.weight(1f).padding(start=12.dp),style=MaterialTheme.typography.titleLarge)
                if(config!=null&&!needsGrant)Switch(enabled,{task{if(it)jobs.resume()else jobs.stop();""}},enabled=!busy)
            }
            Text(status,color=if(config?.problem.isNullOrEmpty())MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            if(config!=null){
                email?.let{Text(it,style=MaterialTheme.typography.bodySmall)}
                Text("最近同步    ${config.lastSuccess?.let(::stamp)?:"暂无"}",Modifier.padding(top=12.dp))
                Text("待同步        $pending 条")
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        }}}
        if(message.isNotBlank())item{
            SelectionContainer{Text(message,color=if(failed)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)}
        }
        if(loaded!=null&&!Publication.configured){
            item{Text("此安装包未配置目标表格。请在构建时设置 fitlog.sheetsId，离线记录不受影响。")}
        }
        if(loaded!=null&&needsGrant&&Publication.configured){
            item{Button({message="";setup=true},Modifier.fillMaxWidth(),enabled=!busy){
                Text(if(config==null)CONNECT else "重新配置服务账号")
            }}
            item{TextButton({dialog=SETUP},enabled=!busy){Text(SETUP)}}
        }
        if(config!=null){
            item{Card{
                (if(needsGrant)listOf("同步记录","同步内容与隐私","解除连接") else listOf("立即同步","补传历史记录","同步记录","同步内容与隐私",if(enabled)"暂停同步"else "恢复同步","解除连接")).forEach{label->
                    TextButton({when(label){
                        "立即同步"->task{app.writeStore.flushAll();dao.sealVersions();jobs.wake(config.epoch);if(dao.pendingVersion()==null)"没有待同步记录"else "已安排同步"}
                        "暂停同步"->task{jobs.stop();"已暂停，新变更不会自动补录"}
                        "恢复同步"->task{jobs.resume();""}
                        else->dialog=label
                    }},Modifier.fillMaxWidth(),enabled=!busy&&when(label){
                        "立即同步","补传历史记录"->enabled&&!config.pausedForAuth
                        "恢复同步"->!config.pausedForAuth
                        else->true
                    }){Text(label,Modifier.weight(1f).padding(8.dp),color=if(label=="解除连接")MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface);Icon(Icons.Default.ChevronRight,null)}
                }
            }}
        }
        item{Spacer(Modifier.height(20.dp))}
    }
    if(dialog.isNotEmpty()){
        val first=runCatching{LocalDate.parse(from)}.getOrNull()
        val last=runCatching{LocalDate.parse(to)}.getOrNull()
        AlertDialog(onDismissRequest={dialog=""},title={Text(dialog)},text={
            when(dialog){
                "补传历史记录"->Column{
                    Text("按日期补传完整记录，跳过内容未变化的日期。")
                    OutlinedTextField(from,{from=it},label={Text("开始 YYYY-MM-DD")},singleLine=true)
                    OutlinedTextField(to,{to=it},label={Text("结束 YYYY-MM-DD")},singleLine=true)
                }
                "同步记录"->LazyColumn(Modifier.heightIn(max=380.dp)){
                    if(rows.isEmpty())item{Text("暂无同步记录")}
                    items(rows,key={it.sequence}){v->ListItem(headlineContent={Text("${LocalDate.ofEpochDay(v.day)} · ${v.event}")},supportingContent={Text("${stamp(v.created)} · ${if(v.sent==null)"待核验"else "已核验"} · #${v.sequence}")})}
                }
                "解除连接"->Text("清除 FitLog 本机加密凭据、同步记录和 $pending 条待发送任务。原始 JSON 文件、表格共享权限和云端历史保留。")
                SETUP->Text("请准备 Google 服务账号 JSON 文件，将原表「健身饮食」共享给文件中的 client_email 并授予编辑权限。\n\n优先使用文件导入，也可手动粘贴完整 JSON。私钥仅在本机加密保存，不随备份转移。不要将文件或私钥发给他人。",Modifier.verticalScroll(rememberScrollState()))
                else->Text(SYNC_SCOPE,Modifier.verticalScroll(rememberScrollState()))
            }
        },confirmButton={TextButton({
            when(dialog){
                "解除连接"->task{jobs.stop(forget=true);"已解除连接"}
                "补传历史记录"->task{"已加入 ${jobs.backfill(first!!.toEpochDay(),last!!.toEpochDay())} 天"}
            }
            dialog=""
        }, enabled=dialog!="补传历史记录"||first!=null&&last!=null&&first<=last){Text("确定")}},
            dismissButton={if(dialog in listOf("解除连接","补传历史记录"))TextButton({dialog=""}){Text("取消")}})
    }
}

private const val INPUT="粘贴授权 JSON"

@Composable private fun AccountSetup(app:FitLogApplication,pending:Int,close:()->Unit,success:()->Unit){
    val jobs=app.sheets
    val ticket=remember{jobs.ticket()}
    val scope=rememberCoroutineScope()
    var account by remember{mutableStateOf<ServiceAccount?>(null)}
    var rawDialog by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var issue by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    fun load(read:()->ServiceAccount){
        busy=true
        issue=""
        account=null
        confirm=false
        scope.launch{
            try{account=withContext(Dispatchers.IO){read()}}
            catch(e:CancellationException){throw e}
            catch(_:Exception){issue=connectionFailure(InvalidAccount())}
            finally{busy=false}
        }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null && !busy)load{
            require(uri.scheme=="content")
            app.contentResolver.openInputStream(uri)?.use(::readAccount)?:throw InvalidAccount()
        }
    }
    BackHandler{if(!busy)close()}
    val scroll=rememberScrollState()
    LaunchedEffect(issue){if(issue.isNotBlank())scroll.animateScrollTo(scroll.maxValue)}
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal=16.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp)){
        PageHeader(CONNECT){IconButton(close,enabled=!busy){Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回")}}
        Card(Modifier.fillMaxWidth()){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("服务账号",style=MaterialTheme.typography.titleMedium)
                val current=account
                if(current==null)Text("优先导入原始 JSON。只有确认开启后才会联网核验，凭据仅在本机加密保存。")
                else SelectionContainer{Text(current.email,color=MaterialTheme.colorScheme.primary)}
                Button({
                    try{picker.launch(arrayOf("application/json","text/plain","application/octet-stream","text/json"))}
                    catch(_:Exception){issue="无法打开文件选择器，可改用粘贴。"}
                },Modifier.fillMaxWidth(),enabled=!busy){Text(if(current==null)"导入 JSON 文件" else "更换 JSON 文件")}
                OutlinedButton({rawDialog=true},Modifier.fillMaxWidth(),enabled=!busy){Text(INPUT)}
            }
        }
        Card(Modifier.fillMaxWidth()){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("目标表格 · 健身饮食",style=MaterialTheme.typography.titleMedium)
                Text("请将原表共享给上方服务账号并授予编辑权限。仅支持以下文件。")
                SelectionContainer{Text(SHEET_URL,style=MaterialTheme.typography.bodySmall)}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(confirm,{confirm=it},enabled=!busy)
                    TextButton({confirm=!confirm},enabled=!busy){Text("确认使用原表「健身饮食」")}
                }
            }
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(SYNC_SCOPE,style=MaterialTheme.typography.bodyMedium)
        Text("首次连接将新增 8 个 FitLog 专页，保留其他页签。"+if(pending>0)"连接后将继续发送本机待同步的 $pending 条记录。" else "不会批量上传历史记录。")
        if(issue.isNotEmpty())SelectionContainer{Text(issue,color=MaterialTheme.colorScheme.error)}
        Button({
            val chosen=account?:return@Button
            busy=true
            issue=""
            scope.launch{
                try{
                    jobs.connect(chosen,SHEET_URL,ticket)
                    account=null
                    success()
                }catch(e:CancellationException){throw e}
                catch(e:Exception){issue=connectionFailure(e)}
                finally{busy=false}
            }
        },Modifier.fillMaxWidth(),enabled=confirm&&account!=null&&!busy){
            Text(if(busy)"处理中…" else "核验并开启同步")
        }
        TextButton(close,Modifier.fillMaxWidth(),enabled=!busy){Text("取消")}
        Spacer(Modifier.height(20.dp))
    }
    if(rawDialog)PasteAccountDialog({rawDialog=false}){raw->
        rawDialog=false
        load{ServiceAccount.parse(raw)}
    }
}

@Composable private fun PasteAccountDialog(close:()->Unit,accept:(String)->Unit){
    // Avoid saved instance state, Autofill and screen capture for the private key.
    var field by remember{mutableStateOf<EditText?>(null)}
    fun dismiss(){
        field?.text?.clear()
        close()
    }
    DisposableEffect(Unit){onDispose{field?.text?.clear()}}
    AlertDialog(onDismissRequest=::dismiss,properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        title={Text(INPUT)},text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("粘贴完整服务账号文件内容。读取后清空输入框，建议随后清除剪贴板。")
                AndroidView(factory={context->EditText(context).apply{
                    isSaveEnabled=false
                    isSaveFromParentEnabled=false
                    importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                    if(android.os.Build.VERSION.SDK_INT>=30)importantForContentCapture=View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
                    inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or
                        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                    filters=arrayOf(android.text.InputFilter.LengthFilter(32769))
                    hint="服务账号 JSON"
                    minLines=2
                    maxLines=4
                    field=this
                }},modifier=Modifier.fillMaxWidth())
            }
        },confirmButton={TextButton({
            val raw=field?.text?.toString().orEmpty()
            field?.text?.clear()
            accept(raw)
        }){Text("读取授权信息")}},dismissButton={TextButton(::dismiss){Text("取消")}})
}
