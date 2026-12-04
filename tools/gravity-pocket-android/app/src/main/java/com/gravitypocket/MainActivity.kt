package com.gravitypocket

import android.os.Bundle
import android.content.Context
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private fun runPackagedNativeProbe(context: Context): String {
    val executable = File(context.applicationInfo.nativeLibraryDir, "libagyprobe.so")
    if (!executable.exists()) return "原生进程测试失败：APK 内未找到测试程序"
    return try {
        val process = ProcessBuilder(executable.absolutePath, "android-app-sandbox")
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
        val exitCode = process.waitFor()
        "退出码：$exitCode\n$output"
    } catch (e: Exception) {
        "启动失败：${e.javaClass.simpleName}: ${e.message}"
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GravityPocketScreen() }
    }
}

private data class FeedItem(
    val title: String,
    val body: String,
    val permissionId: Int? = null,
    val permissionOptions: List<Pair<String, String>> = emptyList()
)

private class AcpClient(
    private val onFeed: (FeedItem) -> Unit,
    private val onState: (String) -> Unit
) {
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private val readerThread: Thread?
    private val sequence = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableFuture<JSONObject>>()
    @Volatile var sessionId: String? = null
        private set

    init {
        readerThread = null
    }

    fun connect(host: String, port: Int, token: String) {
        val s = Socket(host, port)
        s.tcpNoDelay = true
        socket = s
        val out = s.getOutputStream()
        out.write(("TOKEN " + token.trim() + "\n").toByteArray(Charsets.UTF_8))
        out.flush()
        val auth = s.getInputStream().bufferedReader(Charsets.UTF_8).readLine()
        if (auth != "OK") {
            s.close()
            throw IllegalStateException(if (auth == "AUTH_FAILED") "本地桥接令牌错误" else "本地桥接认证失败：$auth")
        }
        writer = out.bufferedWriter(Charsets.UTF_8)
        val thread = Thread { readLoop(s) }
        thread.name = "gravity-acp-reader"
        thread.isDaemon = true
        thread.start()
        onState("本机 ACP 通道已连接")
    }

    private fun readLoop(s: Socket) {
        try {
            val input = s.getInputStream().bufferedReader(Charsets.UTF_8)
            while (!s.isClosed) {
                val line = input.readLine() ?: break
                if (line.isBlank()) continue
                val msg = try { JSONObject(line) } catch (_: Exception) { continue }
                if (msg.has("id") && (msg.has("result") || msg.has("error"))) {
                    val id = msg.optInt("id", -1)
                    pending.remove(id)?.complete(msg)
                    continue
                }
                val method = msg.optString("method")
                val params = msg.optJSONObject("params") ?: JSONObject()
                if (method == "session/request_permission") {
                    val options = mutableListOf<Pair<String, String>>()
                    val arr = params.optJSONArray("options") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        options.add(item.optString("optionId") to item.optString("name", "允许"))
                    }
                    val reqId = msg.optInt("id", -1)
                    onFeed(FeedItem("需要你审批", params.optJSONObject("toolCall")?.optString("title", "Agent 请求执行操作") ?: "Agent 请求执行操作", reqId, options))
                    continue
                }
                if (method == "session/update") {
                    val update = params.optJSONObject("update") ?: JSONObject()
                    val kind = update.optString("sessionUpdate")
                    when (kind) {
                        "agent_message_chunk" -> {
                            val text = update.optJSONObject("content")?.optString("text").orEmpty()
                            if (text.isNotBlank()) onFeed(FeedItem("Antigravity", text))
                        }
                        "tool_call", "tool_call_update" -> {
                            val title = update.optString("title", update.optString("kind", "工具调用"))
                            val status = update.optString("status")
                            onFeed(FeedItem("Agent 工具活动 · $status", title))
                        }
                        "agent_thought_chunk" -> {
                            val text = update.optJSONObject("content")?.optString("text").orEmpty()
                            if (text.isNotBlank()) onFeed(FeedItem("Agent 思考", text))
                        }
                        "current_mode_update" -> onState("Agent 模式：${update.optString("currentModeId")}")
                        else -> if (kind.isNotBlank()) onFeed(FeedItem(kind, update.toString()))
                    }
                }
            }
            onState("ACP 连接已断开")
        } catch (e: Exception) {
            onState("ACP 通道异常：${e.message ?: "未知错误"}")
        } finally {
            pending.values.forEach { it.completeExceptionally(IllegalStateException("ACP 已断开")) }
            pending.clear()
        }
    }

    @Synchronized
    private fun send(json: JSONObject) {
        val w = writer ?: throw IllegalStateException("尚未连接 ACP")
        w.write(json.toString())
        w.newLine()
        w.flush()
    }

    fun request(method: String, params: JSONObject): JSONObject {
        val id = sequence.getAndIncrement()
        val future = CompletableFuture<JSONObject>()
        pending[id] = future
        send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", params))
        val response = future.get()
        if (response.has("error")) {
            val err = response.optJSONObject("error")
            throw IllegalStateException(err?.optString("message") ?: response.toString())
        }
        return response.optJSONObject("result") ?: JSONObject()
    }

    fun initializeAndCreateSession(workspace: String) {
        request("initialize", JSONObject()
            .put("protocolVersion", 1)
            .put("clientInfo", JSONObject().put("name", "GravityPocket").put("version", "0.2.1"))
            .put("clientCapabilities", JSONObject()))
        send(JSONObject().put("jsonrpc", "2.0").put("method", "notifications/initialized").put("params", JSONObject()))
        val result = request("session/new", JSONObject()
            .put("cwd", workspace)
            .put("mcpServers", JSONArray()))
        sessionId = result.optString("sessionId").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("ACP 未返回 sessionId：$result")
        onState("已创建 Antigravity 会话")
    }

    fun prompt(text: String) {
        val sid = sessionId ?: throw IllegalStateException("请先创建会话")
        request("session/prompt", JSONObject()
            .put("sessionId", sid)
            .put("prompt", JSONArray().put(JSONObject().put("type", "text").put("text", text))))
    }

    fun answerPermission(requestId: Int, optionId: String?) {
        val outcome = if (optionId == null) JSONObject().put("outcome", "cancelled")
            else JSONObject().put("outcome", "selected").put("optionId", optionId)
        send(JSONObject().put("jsonrpc", "2.0").put("id", requestId).put("result", JSONObject().put("outcome", outcome)))
    }

    fun close() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        writer = null
    }
}

@Composable
private fun GravityPocketScreen() {
    var host by remember { mutableStateOf("127.0.0.1") }
    var port by remember { mutableStateOf("8765") }
    var token by remember { mutableStateOf("") }
    var workspace by remember { mutableStateOf("/data/data/com.termux/files/home") }
    var prompt by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("未连接。请先在 Termux 启动本机 ACP 桥接脚本。") }
    var busy by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    val feed = remember { mutableStateListOf<FeedItem>() }
    var client by remember { mutableStateOf<AcpClient?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var nativeProbe by remember { mutableStateOf("尚未测试 APK 内原生进程启动能力") }

    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().imePadding().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("GRAVITY POCKET", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text("Antigravity 原生 ACP 手机客户端", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("当前为 ACP 桥接原型。先验证 Android APK 能否直接启动自己打包的原生进程；这不代表 Antigravity CLI 已经能独立运行。", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true
                    nativeProbe = "正在测试 APK 内原生进程……"
                    scope.launch {
                        nativeProbe = withContext(Dispatchers.IO) { runPackagedNativeProbe(context) }
                        busy = false
                    }
                }) { Text("测试 APK 内原生进程") }
                Text(nativeProbe, style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(host, { host = it }, Modifier.weight(1f), label = { Text("本机地址") }, singleLine = true)
                    OutlinedTextField(port, { port = it }, Modifier.width(100.dp), label = { Text("端口") }, singleLine = true)
                }
                OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth(), label = { Text("Termux 一次性令牌") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                OutlinedTextField(workspace, { workspace = it }, Modifier.fillMaxWidth(), label = { Text("项目绝对路径") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy && !connected && token.isNotBlank(), onClick = {
                        busy = true
                        status = "正在连接本机 ACP…"
                        scope.launch {
                            try {
                                val c = AcpClient({ item -> feed.add(item) }, { s -> status = s })
                                withContext(Dispatchers.IO) { c.connect(host.trim(), port.toInt(), token) }
                                withContext(Dispatchers.IO) { c.initializeAndCreateSession(workspace.trim()) }
                                client = c
                                connected = true
                                status = "已连接 Antigravity Agent"
                            } catch (e: Exception) {
                                status = "连接失败：${e.message}"
                            } finally { busy = false }
                        }
                    }) { Text(if (busy) "连接中…" else "连接并新建会话") }
                    OutlinedButton(enabled = connected, onClick = {
                        client?.close()
                        client = null
                        connected = false
                        status = "已断开"
                    }) { Text("断开") }
                }
                Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                HorizontalDivider()
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(feed) { item ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(item.title, fontWeight = FontWeight.Bold)
                                Text(item.body)
                                if (item.permissionId != null) {
                                    Text("这是 Agent 的实际工具权限请求。只批准你看得懂且信任的操作。", style = MaterialTheme.typography.labelSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        item.permissionOptions.forEach { (id, label) ->
                                            Button(onClick = {
                                                client?.answerPermission(item.permissionId, id)
                                                feed.remove(item)
                                            }) { Text(label.ifBlank { "允许" }) }
                                        }
                                        OutlinedButton(onClick = {
                                            client?.answerPermission(item.permissionId, null)
                                            feed.remove(item)
                                        }) { Text("拒绝") }
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = prompt, onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                    label = { Text("给 Antigravity 下达编程任务") }
                )
                Button(
                    enabled = connected && !busy && prompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val task = prompt.trim()
                        prompt = ""
                        busy = true
                        feed.add(FeedItem("你", task))
                        scope.launch {
                            try { withContext(Dispatchers.IO) { client?.prompt(task) } }
                            catch (e: Exception) { status = "发送失败：${e.message}" }
                            finally { busy = false }
                        }
                    }
                ) { Text(if (busy) "处理中…" else "发送给 Antigravity") }
                Text("首次配置：安装 Termux → 安装官方 agy CLI → agy acp --login → 启动 README-ACP.md 中的本地桥接命令。", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
