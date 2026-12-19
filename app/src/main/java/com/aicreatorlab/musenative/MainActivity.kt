package com.aicreatorlab.musenative

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

// Colors matching Muse dark obsidian aesthetic
private val BgDark = Color(0xFF07090F)
private val SurfaceDark = Color(0xFF111521)
private val Surface2Dark = Color(0xFF181F31)
private val BorderSubtle = Color(0x1FFFFFFF)
private val TextPrimary = Color(0xFFF5F7FC)
private val TextMuted = Color(0xFF939DB4)
private val AccentIndigo = Color(0xFF6366F1)
private val AccentPurple = Color(0xFFA855F7)
private val AccentCyan = Color(0xFF22D3EE)
private val AccentGreen = Color(0xFF22C55E)
private val AccentRed = Color(0xFFEF4444)

data class PendingAction(
    val type: String,
    val title: String,
    val amount: Double = 0.0,
    val text: String = "",
    val due: String = "",
    val phone: String = "",
    val message: String = "",
    val to: String = "",
    val subject: String = "",
    val body: String = ""
)

data class ChatItem(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean = false,
    val text: String = "",
    val action: PendingAction? = null,
    val actionStatus: String = "pending" // pending, approved, rejected
)

data class LedgerEntry(
    val id: String = UUID.randomUUID().toString(),
    val amount: Double,
    val note: String,
    val isIncome: Boolean
)

data class TaskItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val due: String,
    val done: Boolean = false
)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = BgDark,
                    surface = SurfaceDark,
                    primary = AccentIndigo,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                MuseNativeApp(
                    onSpeak = { speakText(it) },
                    onStopSpeak = { tts?.stop() }
                )
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("hi", "IN")
            ttsReady = true
        }
    }

    private fun speakText(text: String) {
        if (!ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}

private object Store {
    private const val PREF = "muse_native_prefs"

    fun saveSettings(ctx: Context, name: String, model: String, key: String, tts: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("name", name)
            .putString("model", model)
            .putString("key", key)
            .putBoolean("tts", tts)
            .apply()
    }

    fun getName(ctx: Context): String = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("name", "Muse") ?: "Muse"
    fun getModel(ctx: Context): String = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
    fun getKey(ctx: Context): String = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("key", "") ?: ""
    fun getTts(ctx: Context): Boolean = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("tts", true)

    fun saveLedger(ctx: Context, items: List<LedgerEntry>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("amount", it.amount); put("note", it.note); put("isIncome", it.isIncome)
            })
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("ledger", arr.toString()).apply()
    }

    fun loadLedger(ctx: Context): List<LedgerEntry> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("ledger", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                LedgerEntry(o.optString("id"), o.optDouble("amount"), o.optString("note"), o.optBoolean("isIncome"))
            }
        }.getOrDefault(emptyList())
    }

    fun saveTasks(ctx: Context, items: List<TaskItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("text", it.text); put("due", it.due); put("done", it.done)
            })
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("tasks", arr.toString()).apply()
    }

    fun loadTasks(ctx: Context): List<TaskItem> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("tasks", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TaskItem(o.optString("id"), o.optString("text"), o.optString("due"), o.optBoolean("done"))
            }
        }.getOrDefault(emptyList())
    }

    fun saveMemory(ctx: Context, items: List<String>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("memory", arr.toString()).apply()
    }

    fun loadMemory(ctx: Context): List<String> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("memory", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.getString(i) }
        }.getOrDefault(emptyList())
    }
}

private suspend fun callGeminiFast(
    apiKey: String,
    preferredModel: String,
    agentName: String,
    userText: String,
    recentChat: List<ChatItem>,
    memories: List<String>,
    totalIncome: Double,
    totalExpense: Double
): Pair<String, List<PendingAction>> = withContext(Dispatchers.IO) {
    if (apiKey.isBlank()) {
        val lower = userText.lowercase()
        val num = Regex("""(\d+(?:\.\d+)?)""").find(userText)?.groupValues?.get(1)?.toDoubleOrNull()
        if ((lower.contains("income") || lower.contains("earning") || lower.contains("kamai")) && num != null) {
            return@withContext "₹${num.toInt()} income card ready hai. Approve karo." to listOf(
                PendingAction(type = "add_income", title = "Add Income", amount = num, text = userText)
            )
        }
        if ((lower.contains("expense") || lower.contains("kharch") || lower.contains("petrol")) && num != null) {
            return@withContext "₹${num.toInt()} expense card ready hai. Approve karo." to listOf(
                PendingAction(type = "add_expense", title = "Add Expense", amount = num, text = userText)
            )
        }
        if (lower.contains("task") || lower.contains("reminder")) {
            return@withContext "Task card ready hai. Save karne ke liye Approve dabao." to listOf(
                PendingAction(type = "add_task", title = "Add Task", text = userText, due = "Upcoming")
            )
        }
        return@withContext "Offline Demo Mode active hai. Connect tab mein apni Gemini API key daalo!" to emptyList()
    }

    val memStr = if (memories.isEmpty()) "None" else memories.take(8).joinToString("; ")
    val sys = """You are "$agentName", a fast personal AI agent speaking crisp Hinglish (Roman script).
Memory: $memStr | Income: ₹${totalIncome.toInt()} | Expense: ₹${totalExpense.toInt()}
Respond ONLY valid JSON: {"reply":"short reply","actions":[]}
Allowed actions:
{"type":"add_income","title":"Add Income","amount":1200,"text":"note"}
{"type":"add_expense","title":"Add Expense","amount":150,"text":"note"}
{"type":"add_task","title":"Add Task","text":"task","due":"Tomorrow 8 AM"}
{"type":"save_memory","title":"Save Memory","text":"fact"}
{"type":"draft_whatsapp","title":"WhatsApp Draft","phone":"","message":"hi"}
{"type":"draft_email","title":"Email Draft","to":"","subject":"sub","body":"msg"}"""

    val models = listOf(preferredModel, "gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-2.5-flash-lite")
        .filter { it.isNotBlank() }
        .distinct()

    val contents = JSONArray()
    recentChat.filter { it.action == null && !it.text.startsWith("Error:") }.takeLast(4).forEach {
        contents.put(JSONObject().apply {
            put("role", if (it.isUser) "user" else "model")
            put("parts", JSONArray().put(JSONObject().put("text", it.text)))
        })
    }
    contents.put(JSONObject().apply {
        put("role", "user")
        put("parts", JSONArray().put(JSONObject().put("text", userText)))
    })

    var lastError = "All models busy"
    for (model in models) {
        try {
            val encodedModel = URLEncoder.encode(model, "UTF-8")
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent?key=$encodedKey"

            fun makeReq(useThinkingOff: Boolean): Pair<Int, String> {
                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                    put("contents", contents)
                    put("generationConfig", JSONObject().apply {
                        put("responseMimeType", "application/json")
                        if (useThinkingOff) {
                            put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                        }
                    })
                }
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 20000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let { BufferedReader(InputStreamReader(it)).readText() } ?: ""
                conn.disconnect()
                return code to body
            }

            var (code, body) = makeReq(useThinkingOff = true)
            if (code == 400) {
                val retry = makeReq(useThinkingOff = false)
                code = retry.first
                body = retry.second
            }

            if (code == 429 || code == 503 || code == 404) {
                lastError = "$model ($code)"
                continue
            }
            if (code !in 200..299) {
                lastError = "HTTP $code"
                continue
            }

            val root = JSONObject(body)
            val text = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "{}") ?: "{}"

            val clean = text.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val obj = runCatching { JSONObject(clean) }.getOrElse {
                return@withContext clean to emptyList()
            }
            val reply = obj.optString("reply", "Done!")
            val actions = mutableListOf<PendingAction>()
            val arr = obj.optJSONArray("actions")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    actions.add(
                        PendingAction(
                            type = a.optString("type"),
                            title = a.optString("title", "Confirm Action"),
                            amount = a.optDouble("amount", 0.0),
                            text = a.optString("text", a.optString("note", "")),
                            due = a.optString("due", "Today"),
                            phone = a.optString("phone", ""),
                            message = a.optString("message", ""),
                            to = a.optString("to", ""),
                            subject = a.optString("subject", ""),
                            body = a.optString("body", "")
                        )
                    )
                }
            }
            return@withContext reply to actions
        } catch (e: Exception) {
            lastError = e.message ?: "Network error"
        }
    }
    throw Exception(lastError)
}

@Composable
fun LivingOrb(size: Dp) {
    val transition = rememberInfiniteTransition(label = "orb")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart),
        label = "angle"
    )
    Canvas(modifier = Modifier.size(size).clip(CircleShape)) {
        rotate(angle) {
            drawCircle(
                brush = Brush.sweepGradient(
                    listOf(AccentIndigo, AccentPurple, AccentCyan, AccentIndigo)
                )
            )
        }
    }
}

@Composable
fun MuseNativeApp(onSpeak: (String) -> Unit, onStopSpeak: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by remember { mutableIntStateOf(0) } // 0 Home, 1 Chat, 2 Tools, 3 Connect
    var agentName by remember { mutableStateOf(Store.getName(ctx)) }
    var modelName by remember { mutableStateOf(Store.getModel(ctx)) }
    var apiKey by remember { mutableStateOf(Store.getKey(ctx)) }
    var ttsEnabled by remember { mutableStateOf(Store.getTts(ctx)) }

    var ledger by remember { mutableStateOf(Store.loadLedger(ctx)) }
    var tasks by remember { mutableStateOf(Store.loadTasks(ctx)) }
    var memories by remember { mutableStateOf(Store.loadMemory(ctx)) }
    var messages by remember {
        mutableStateOf(
            listOf(
                ChatItem(
                    isUser = false,
                    text = "Native Muse ready hai! Zero WebView, 60fps Kotlin + Jetpack Compose speed. Bolkar ya likhkar task, income, expense ya draft do!"
                )
            )
        )
    }

    var input by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    val totalIncome = ledger.filter { it.isIncome }.sumOf { it.amount }
    val totalExpense = ledger.filter { !it.isIncome }.sumOf { it.amount }
    val netProfit = totalIncome - totalExpense

    fun submitMessage(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || loading) return
        input = ""
        tab = 1
        val userMsg = ChatItem(isUser = true, text = text)
        messages = messages + userMsg
        loading = true

        scope.launch {
            try {
                val (reply, actions) = callGeminiFast(
                    apiKey = apiKey.trim(),
                    preferredModel = modelName.trim(),
                    agentName = agentName.ifBlank { "Muse" },
                    userText = text,
                    recentChat = messages,
                    memories = memories,
                    totalIncome = totalIncome,
                    totalExpense = totalExpense
                )
                val additions = mutableListOf(ChatItem(isUser = false, text = reply))
                actions.forEach { additions.add(ChatItem(isUser = false, action = it)) }
                messages = messages + additions
                if (ttsEnabled) onSpeak(reply)
            } catch (e: Exception) {
                messages = messages + ChatItem(isUser = false, text = "Error: ${e.message}. Connect tab check karo.")
            } finally {
                loading = false
            }
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) submitMessage(spoken)
        }
    }

    fun launchVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Bolo apne Muse ko...")
        }
        runCatching { voiceLauncher.launch(intent) }
            .onFailure { Toast.makeText(ctx, "Voice input available nahi hai", Toast.LENGTH_SHORT).show() }
    }

    fun handleAction(itemId: String, approve: Boolean) {
        val item = messages.find { it.id == itemId } ?: return
        val a = item.action ?: return
        messages = messages.map {
            if (it.id == itemId) it.copy(actionStatus = if (approve) "approved" else "rejected") else it
        }
        if (!approve) return

        when (a.type) {
            "add_income" -> {
                ledger = listOf(LedgerEntry(amount = a.amount, note = a.text.ifBlank { a.title }, isIncome = true)) + ledger
                Store.saveLedger(ctx, ledger)
            }
            "add_expense" -> {
                ledger = listOf(LedgerEntry(amount = a.amount, note = a.text.ifBlank { a.title }, isIncome = false)) + ledger
                Store.saveLedger(ctx, ledger)
            }
            "add_task" -> {
                tasks = listOf(TaskItem(text = a.text.ifBlank { a.title }, due = a.due.ifBlank { "Today" })) + tasks
                Store.saveTasks(ctx, tasks)
            }
            "save_memory" -> {
                val fact = a.text.ifBlank { a.title }
                memories = listOf(fact) + memories
                Store.saveMemory(ctx, memories)
            }
            "draft_whatsapp" -> {
                val phone = a.phone.replace(Regex("\\D"), "")
                val encoded = URLEncoder.encode(a.message, "UTF-8")
                val url = if (phone.isNotBlank()) "https://wa.me/$phone?text=$encoded" else "https://wa.me/?text=$encoded"
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
            "draft_email" -> {
                val uri = Uri.parse("mailto:${Uri.encode(a.to)}?subject=${Uri.encode(a.subject)}&body=${Uri.encode(a.body)}")
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }
        }
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LivingOrb(32.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(agentName.ifBlank { "Muse Native" }, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            if (apiKey.isBlank()) "Demo Mode • Add Key" else "$modelName • Native",
                            color = if (apiKey.isBlank()) Color(0xFFF59E0B) else AccentGreen,
                            fontSize = 11.sp
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Surface2Dark)
                            .clickable { launchVoice() },
                        contentAlignment = Alignment.Center
                    ) { Text("🎙️", fontSize = 15.sp) }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Surface2Dark)
                            .clickable {
                                ttsEnabled = !ttsEnabled
                                if (!ttsEnabled) onStopSpeak()
                                Store.saveSettings(ctx, agentName, modelName, apiKey, ttsEnabled)
                            },
                        contentAlignment = Alignment.Center
                    ) { Text(if (ttsEnabled) "🔊" else "🔇", fontSize = 15.sp) }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                val tabs = listOf("✨" to "Home", "💬" to "Muse", "📊" to "Tools", "🔗" to "Connect")
                tabs.forEachIndexed { idx, (icon, label) ->
                    NavigationBarItem(
                        selected = tab == idx,
                        onClick = { tab = idx },
                        icon = { Text(icon, fontSize = 17.sp) },
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding).background(BgDark)) {
            when (tab) {
                0 -> HomeScreen(
                    agentName = agentName,
                    income = totalIncome,
                    expense = totalExpense,
                    profit = netProfit,
                    pendingTasks = tasks.count { !it.done },
                    onVoice = { launchVoice() },
                    onOpenChat = { tab = 1 },
                    onQuickPrompt = { submitMessage(it) }
                )
                1 -> ChatScreen(
                    messages = messages,
                    input = input,
                    loading = loading,
                    onInputChange = { input = it },
                    onSend = { submitMessage(input) },
                    onVoice = { launchVoice() },
                    onAction = { id, approve -> handleAction(id, approve) }
                )
                2 -> ToolsScreen(
                    ledger = ledger,
                    tasks = tasks,
                    memories = memories,
                    onToggleTask = { id ->
                        tasks = tasks.map { if (it.id == id) it.copy(done = !it.done) else it }
                        Store.saveTasks(ctx, tasks)
                    },
                    onDeleteTask = { id ->
                        tasks = tasks.filterNot { it.id == id }
                        Store.saveTasks(ctx, tasks)
                    },
                    onDeleteLedger = { id ->
                        ledger = ledger.filterNot { it.id == id }
                        Store.saveLedger(ctx, ledger)
                    },
                    onDeleteMemory = { idx ->
                        memories = memories.toMutableList().also { it.removeAt(idx) }
                        Store.saveMemory(ctx, memories)
                    }
                )
                3 -> ConnectScreen(
                    agentName = agentName,
                    modelName = modelName,
                    apiKey = apiKey,
                    onSave = { n, m, k ->
                        agentName = n
                        modelName = m
                        apiKey = k
                        Store.saveSettings(ctx, n, m, k, ttsEnabled)
                        Toast.makeText(ctx, "Saved!", Toast.LENGTH_SHORT).show()
                    },
                    onReset = {
                        ledger = emptyList()
                        tasks = emptyList()
                        memories = emptyList()
                        Store.saveLedger(ctx, ledger)
                        Store.saveTasks(ctx, tasks)
                        Store.saveMemory(ctx, memories)
                        Toast.makeText(ctx, "Data cleared", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}

@Composable
fun HomeScreen(
    agentName: String,
    income: Double,
    expense: Double,
    profit: Double,
    pendingTasks: Int,
    onVoice: () -> Unit,
    onOpenChat: () -> Unit,
    onQuickPrompt: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LivingOrb(96.dp)
                Spacer(Modifier.height(12.dp))
                Text("${agentName.ifBlank { "Muse" }} Native", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text("60fps Kotlin + Jetpack Compose • Zero WebView", fontSize = 12.sp, color = TextMuted)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onVoice, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo)) {
                        Text("🎙️ Voice")
                    }
                    OutlinedButton(onClick = onOpenChat, modifier = Modifier.weight(1f)) {
                        Text("💬 Chat", color = TextPrimary)
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard("Income", "₹${income.toInt()}", AccentGreen, Modifier.weight(1f))
                StatCard("Expense", "₹${expense.toInt()}", AccentRed, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard("Net Profit", "₹${profit.toInt()}", if (profit >= 0) AccentGreen else AccentRed, Modifier.weight(1f))
                StatCard("Open Tasks", "$pendingTasks", AccentCyan, Modifier.weight(1f))
            }
        }
        item { Text("QUICK ACTIONS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextMuted) }
        val quick = listOf(
            "📈 Log Income ₹1200" to "Aaj 1200 rupaye delivery earning hui",
            "💸 Log Expense ₹150" to "Aaj petrol ke 150 rupaye kharch hue",
            "✅ Add Task" to "Kal subah 8 baje gym ka task add karo",
            "📲 WhatsApp Draft" to "Rahul ko WhatsApp draft banao: Bhai kal milte hain"
        )
        items(quick) { (label, prompt) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceDark)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                    .clickable { onQuickPrompt(prompt) }
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("→", color = TextMuted)
            }
        }
    }
}

@Composable
fun StatCard(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark)
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text(label, fontSize = 11.sp, color = TextMuted)
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
fun ChatScreen(
    messages: List<ChatItem>,
    input: String,
    loading: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onVoice: () -> Unit,
    onAction: (String, Boolean) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages, key = { it.id }) { m ->
                if (m.action != null) {
                    val a = m.action
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Surface2Dark)
                            .border(1.dp, AccentIndigo.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Text("APPROVAL • ${a.type.uppercase()}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = AccentCyan)
                        Spacer(Modifier.height(3.dp))
                        Text(a.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        val detail = when (a.type) {
                            "add_income", "add_expense" -> "₹${a.amount.toInt()} • ${a.text}"
                            "add_task" -> "${a.text} • ${a.due}"
                            "draft_whatsapp" -> a.message
                            "draft_email" -> "${a.to} • ${a.subject}"
                            else -> a.text
                        }
                        Text(detail, fontSize = 12.sp, color = TextMuted)
                        Spacer(Modifier.height(8.dp))
                        when (m.actionStatus) {
                            "pending" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onAction(m.id, true) },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)
                                ) { Text("✓ Approve", color = Color(0xFF05210E), fontWeight = FontWeight.Bold) }
                                OutlinedButton(onClick = { onAction(m.id, false) }, modifier = Modifier.weight(1f)) {
                                    Text("✕ Reject", color = TextMuted)
                                }
                            }
                            "approved" -> Text("✓ Approved & Saved", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            else -> Text("✕ Rejected", color = AccentRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (m.isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 290.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (m.isUser) AccentIndigo else SurfaceDark)
                                .border(1.dp, if (m.isUser) Color.Transparent else BorderSubtle, RoundedCornerShape(16.dp))
                                .padding(horizontal = 13.dp, vertical = 10.dp)
                        ) {
                            Text(m.text, color = TextPrimary, fontSize = 14.sp)
                        }
                    }
                }
            }
            if (loading) {
                item { Text("Soch raha hoon...", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(4.dp)) }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Surface2Dark)
                    .clickable { onVoice() },
                contentAlignment = Alignment.Center
            ) { Text("🎙️", fontSize = 17.sp) }

            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Muse ko bolo...", color = TextMuted, fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(AccentIndigo)
                    .clickable { onSend() },
                contentAlignment = Alignment.Center
            ) { Text("➤", color = Color.White, fontSize = 16.sp) }
        }
    }
}

@Composable
fun ToolsScreen(
    ledger: List<LedgerEntry>,
    tasks: List<TaskItem>,
    memories: List<String>,
    onToggleTask: (String) -> Unit,
    onDeleteTask: (String) -> Unit,
    onDeleteLedger: (String) -> Unit,
    onDeleteMemory: (Int) -> Unit
) {
    var sub by remember { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Profit", "Tasks", "Memory").forEachIndexed { idx, label ->
                FilterChip(selected = sub == idx, onClick = { sub = idx }, label = { Text(label) })
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (sub) {
                0 -> {
                    if (ledger.isEmpty()) item { Text("Abhi koi income/expense nahi hai.", color = TextMuted) }
                    items(ledger, key = { it.id }) { e ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceDark).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${if (e.isIncome) "+" else "-"}₹${e.amount.toInt()} • ${e.note}",
                                    color = if (e.isIncome) AccentGreen else AccentRed,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text("✕", color = TextMuted, modifier = Modifier.clickable { onDeleteLedger(e.id) }.padding(6.dp))
                        }
                    }
                }
                1 -> {
                    if (tasks.isEmpty()) item { Text("Abhi koi task nahi hai.", color = TextMuted) }
                    items(tasks, key = { it.id }) { t ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceDark).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f).clickable { onToggleTask(t.id) }) {
                                Text(
                                    t.text,
                                    color = if (t.done) TextMuted else TextPrimary,
                                    textDecoration = if (t.done) TextDecoration.LineThrough else TextDecoration.None
                                )
                                Text(t.due, color = TextMuted, fontSize = 11.sp)
                            }
                            Text("✕", color = TextMuted, modifier = Modifier.clickable { onDeleteTask(t.id) }.padding(6.dp))
                        }
                    }
                }
                else -> {
                    if (memories.isEmpty()) item { Text("Abhi koi memory saved nahi hai.", color = TextMuted) }
                    items(memories.size) { idx ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceDark).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(memories[idx], color = TextPrimary, modifier = Modifier.weight(1f))
                            Text("✕", color = TextMuted, modifier = Modifier.clickable { onDeleteMemory(idx) }.padding(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectScreen(
    agentName: String,
    modelName: String,
    apiKey: String,
    onSave: (String, String, String) -> Unit,
    onReset: () -> Unit
) {
    var name by remember { mutableStateOf(agentName) }
    var model by remember { mutableStateOf(modelName) }
    var key by remember { mutableStateOf(apiKey) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("AI BRAIN SETTINGS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextMuted)
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Agent Name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Gemini Model (auto-fallback enabled)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("Gemini API Key") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { onSave(name, model, key) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = AccentIndigo)
        ) { Text("Save Settings") }

        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
            Text("Reset Tasks / Profit / Memory", color = AccentRed)
        }
    }
}
