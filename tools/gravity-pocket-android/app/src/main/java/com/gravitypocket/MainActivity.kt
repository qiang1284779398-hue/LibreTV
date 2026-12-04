package com.gravitypocket

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GravityPocketApp() }
    }
}

private data class ChatMessage(val id: Long, val text: String, val fromUser: Boolean)
private class LocalAssistant(private val engine: Engine, private val conversation: Conversation) {
    suspend fun ask(text: String, onChunk: (String) -> Unit) {
        conversation.sendMessageAsync(text).collect { message ->
            if (message.finishReason == null) {
                val chunk = message.toString()
                if (chunk.isNotBlank()) onChunk(chunk)
            }
        }
    }
    fun close() { try { conversation.close() } catch (_: Exception) {}; try { engine.close() } catch (_: Exception) {} }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GravityPocketApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var modelFile by remember { mutableStateOf<File?>(null) }
    var assistant by remember { mutableStateOf<LocalAssistant?>(null) }
    var loading by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("先导入本地模型。模型在手机运行，不需要 API Key 或云端中转。") }
    var input by remember { mutableStateOf("") }
    var codingMode by remember { mutableStateOf(true) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var nextId by remember { mutableLongStateOf(1L) }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            loading = true
            status = "正在导入模型文件…"
            scope.launch {
                try {
                    val target = File(context.filesDir, "assistant-model.litertlm")
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        } ?: error("无法读取所选文件")
                    }
                    modelFile = target
                    status = "模型已导入，点击「加载模型」"
                } catch (e: Exception) {
                    status = "导入失败：${e.message}"
                } finally { loading = false }
            }
        }
    }

    MaterialTheme(colorScheme = lightColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF176B5B),
        secondary = androidx.compose.ui.graphics.Color(0xFF526B64),
        background = androidx.compose.ui.graphics.Color(0xFFF7F8F6),
        surface = androidx.compose.ui.graphics.Color(0xFFFFFFFF)
    )) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Pocket AI", fontWeight = FontWeight.Bold)
                            Text(if (assistant != null) "本地模型 · 已就绪" else "完全本地运行", style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    actions = {
                        IconButton(onClick = { codingMode = !codingMode }) {
                            Icon(Icons.Default.Code, contentDescription = "切换编程模式")
                        }
                        IconButton(onClick = {
                            assistant?.close()
                            assistant = null
                            modelFile = null
                            status = "请选择模型文件"
                        }) { Icon(Icons.Default.Settings, contentDescription = "模型设置") }
                    }
                )
            },
            bottomBar = {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = input, onValueChange = { input = it },
                                modifier = Modifier.weight(1f), placeholder = { Text("给 AI 发消息…") },
                                maxLines = 5, shape = RoundedCornerShape(24.dp)
                            )
                            FilledIconButton(
                                enabled = assistant != null && !generating && input.isNotBlank(),
                                onClick = {
                                    val prompt = input.trim()
                                    input = ""
                                    messages.add(ChatMessage(nextId++, prompt, true))
                                    messages.add(ChatMessage(nextId++, "", false))
                                    generating = true
                                    scope.launch {
                                        try {
                                            val system = if (codingMode) "你是手机本地编程助手。回答中文。先理解需求，再给出可执行、可验证的步骤；不要声称执行了实际上未执行的操作。当前版本没有自动访问用户文件或运行终端的权限。" else "你是一个有帮助、诚实的中文 AI 助手。"
                                            assistant?.ask("$system\n\n用户：$prompt") { chunk ->
                                                val last = messages.lastOrNull()
                                                if (last != null && !last.fromUser) {
                                                    val index = messages.lastIndex
                                                    messages[index] = last.copy(text = last.text + chunk)
                                                }
                                            }
                                        } catch (e: Exception) {
                                            messages.add(ChatMessage(nextId++, "生成失败：${e.message}", false))
                                            status = "推理错误：${e.message}"
                                        } finally { generating = false }
                                    }
                                },
                                shape = CircleShape
                            ) { Icon(Icons.Default.ArrowUpward, contentDescription = "发送") }
                        }
                        Text(if (codingMode) "编程模式 · 模型在本机推理" else "普通对话 · 模型在本机推理", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (assistant == null) {
                    Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(76.dp)) {
                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Code, null, modifier = Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary) }
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("你的私人本地 AI", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text("像 ChatGPT 一样对话，但模型直接在手机运行。无需账号、API Key、Termux 或服务器。", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(18.dp))
                        Button(enabled = !loading, onClick = { modelPicker.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(6.dp))
                            Text("导入 .litertlm 模型")
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(enabled = modelFile != null && !loading, onClick = {
                            loading = true
                            status = "正在加载本地模型，首次可能需要几十秒…"
                            scope.launch {
                                try {
                                    val file = modelFile ?: error("请先导入模型")
                                    val engine = withContext(Dispatchers.IO) {
                                        Engine(EngineConfig(modelPath = file.absolutePath, backend = Backend.CPU(), cacheDir = context.cacheDir.absolutePath)).also { it.initialize() }
                                    }
                                    val conversation = engine.createConversation(ConversationConfig(
                                        systemInstruction = com.google.ai.edge.litertlm.Contents.of(if (codingMode) "你是手机本地编程助手。使用中文，诚实说明能力边界。" else "你是一个有帮助、诚实的中文 AI 助手。")
                                    ))
                                    assistant = LocalAssistant(engine, conversation)
                                    status = "本地模型已就绪"
                                    messages.add(ChatMessage(nextId++, "你好！我是运行在你手机上的本地 AI。你可以直接开始对话。", false))
                                } catch (e: Exception) { status = "模型加载失败：${e.message}" }
                                finally { loading = false }
                            }
                        }) { Text("加载模型") }
                        Spacer(Modifier.height(14.dp))
                        Text(status, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(18.dp))
                        Text("推荐起步模型：Gemma 3 1B INT4（约 584 MB，需接受 Gemma 使用条款）。", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://huggingface.co/litert-community/Gemma3-1B-IT"))
                            context.startActivity(intent)
                        }) { Text("打开模型下载页") }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().weight(1f).padding(horizontal = 12.dp),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(messages, key = { it.id }) { message ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start) {
                                Surface(
                                    color = if (message.fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(18.dp),
                                    tonalElevation = 1.dp,
                                    modifier = Modifier.widthIn(max = 320.dp)
                                ) {
                                    Text(message.text.ifBlank { if (generating) "正在思考…" else "" }, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    Text(status, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
