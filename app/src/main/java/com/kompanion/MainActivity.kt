package com.kompanion

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.kompanion.memorykeep.data.db.MemoryKeepDatabase
import com.kompanion.memorykeep.data.model.*
import com.kompanion.memorykeep.service.*
import com.kompanion.memorykeep.ui.ChatScreen
import com.kompanion.memorykeep.ui.MemoryGraphScreen
import com.kompanion.memorykeep.ui.SplashScreen
import com.kompanion.memorykeep.worker.ContinuityOrchestrator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class MainActivity : ComponentActivity() {

    private lateinit var database: MemoryKeepDatabase
    private lateinit var llmService: LLMService
    private lateinit var siftEngine: SiftEngine
    private lateinit var orchestrator: ContinuityOrchestrator

    private var companionName: String = "Companion"
    private var coreBeing: String = ""
    private var coreDirectives: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize database and services
        database = MemoryKeepDatabase.getDatabase(this)
        llmService = MlKitLLMService(this)
        siftEngine = SiftEngine(database.memoryKeepDao(), llmService)
        orchestrator = ContinuityOrchestrator(database.memoryKeepDao(), llmService)

        // Sidecar Reboot recovery sequence (non-blocking)
        lifecycleScope.launch {
            orchestrator.recoverPendingConsolidations()
        }

        // Load Core Being & Directives from assets
        loadAssets()

        setContent {
            var showSplash by remember { mutableStateOf(true) }

            if (showSplash) {
                SplashScreen(onTimeout = { showSplash = false })
            } else {
                var selectedTab by remember { mutableIntStateOf(0) }
                val messagesList = remember { mutableStateListOf<StreamMessage>() }
                val nodesList = remember { mutableStateListOf<MemoryNode>() }
                val edgesList = remember { mutableStateListOf<MemoryEdge>() }

                // Observe stream database flow
                LaunchedEffect(Unit) {
                    database.memoryKeepDao().getStreamMessagesFlow().collect { msgs ->
                        messagesList.clear()
                        messagesList.addAll(msgs)
                    }
                }

                // Sync database tables on change
                val refreshDatabaseState = {
                    lifecycleScope.launch {
                        val nodes = database.memoryKeepDao().getAllNodes()
                        nodesList.clear()
                        nodesList.addAll(nodes)

                        val edges = database.memoryKeepDao().getAllEdges()
                        edgesList.clear()
                        edgesList.addAll(edges)
                    }
                }

                // Initial load of tables
                LaunchedEffect(Unit) {
                    refreshDatabaseState()
                }

                Scaffold(
                    bottomBar = {
                        NavigationBar(containerColor = Color(0xFF1E1E1E), contentColor = Color.White) {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Default.Home, contentDescription = "Chat") },
                                label = { Text("Chat with $companionName", color = Color.White) }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Default.Info, contentDescription = "Graph") },
                                label = { Text("Memory Vault", color = Color.White) }
                            )
                        }
                    }
                ) { paddingValues ->
                    Box(modifier = Modifier.padding(paddingValues)) {
                        if (selectedTab == 0) {
                            ChatScreen(
                                companionName = companionName,
                                messages = messagesList,
                                onSendMessage = { content, attachmentUri, mimeType, displayName ->
                                    lifecycleScope.launch {
                                        val userMsgId = UUID.randomUUID().toString()
                                        var localCachedUriStr: String? = null
                                        var attachedBitmap: Bitmap? = null
                                        var extractedText: String? = null

                                        if (attachmentUri != null && displayName != null) {
                                            val cacheFile = copyUriToCache(attachmentUri, displayName)
                                            if (cacheFile != null) {
                                                localCachedUriStr = cacheFile.toURI().toString()
                                                
                                                if (mimeType?.startsWith("image/") == true) {
                                                    attachedBitmap = try {
                                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                                                            val source = android.graphics.ImageDecoder.createSource(contentResolver, attachmentUri)
                                                            android.graphics.ImageDecoder.decodeBitmap(source)
                                                        } else {
                                                            @Suppress("DEPRECATION")
                                                            android.provider.MediaStore.Images.Media.getBitmap(contentResolver, attachmentUri)
                                                        }
                                                    } catch (e: Exception) {
                                                        null
                                                    }
                                                } else if (isTextType(mimeType, displayName)) {
                                                    extractedText = readTextFromUri(attachmentUri)
                                                }
                                            }
                                        }

                                        // 1. Process user message & Sift classification (with attachment cache & text context)
                                        siftEngine.processUserMessage(
                                            content = content,
                                            messageId = userMsgId,
                                            attachmentUri = localCachedUriStr,
                                            attachmentType = mimeType,
                                            attachmentText = extractedText
                                        )
                                        refreshDatabaseState()

                                        // 2. Hybrid Graph recall retrieval
                                        val recall = siftEngine.retrieveGraphRecallContext(content)
                                        val systemPrompt = buildSystemPrompt(recall)

                                        // 3. Temporarily map messages in memory to append document contents for LLM context window
                                        val currentMessages = database.memoryKeepDao().getAllStreamMessages().map { msg ->
                                            if (msg.attachmentUri != null && msg.attachmentType != null && isTextType(msg.attachmentType, msg.attachmentUri)) {
                                                val text = readTextFromCachedUri(msg.attachmentUri)
                                                if (!text.isNullOrEmpty()) {
                                                    msg.copy(content = "${msg.content}\n[Attached Document Content]:\n$text")
                                                } else msg
                                            } else msg
                                        }

                                        // 4. Generate AI response
                                        val aiResponse = llmService.generateChatResponse(systemPrompt, currentMessages, attachedBitmap)

                                        val companionMsgId = UUID.randomUUID().toString()
                                        database.memoryKeepDao().insertMessage(
                                            StreamMessage(
                                                messageId = companionMsgId,
                                                sender = "companion",
                                                content = aiResponse,
                                                timestamp = System.currentTimeMillis()
                                            )
                                        )
                                        refreshDatabaseState()

                                        val updatedStream = database.memoryKeepDao().getAllStreamMessages()
                                        if (updatedStream.size > 6) {
                                            orchestrator.consolidateStream()
                                            refreshDatabaseState()
                                        }
                                    }
                                },
                                onTriggerConsolidate = {
                                    lifecycleScope.launch {
                                        orchestrator.consolidateStream()
                                        refreshDatabaseState()
                                    }
                                },
                                onDownloadAttachment = { message ->
                                    val uriStr = message.attachmentUri
                                    val mimeType = message.attachmentType
                                    if (uriStr != null) {
                                        try {
                                            val name = uriStr.substringAfterLast("_", "attachment")
                                            val resultUri = saveFileToDownloads(uriStr, mimeType, name)
                                            if (resultUri != null) {
                                                android.widget.Toast.makeText(this@MainActivity, "Saved to Downloads: $name", android.widget.Toast.LENGTH_SHORT).show()
                                            } else {
                                                android.widget.Toast.makeText(this@MainActivity, "Failed to save file", android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        } catch (e: Exception) {
                                            android.widget.Toast.makeText(this@MainActivity, "Error: ${e.localizedMessage}", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                siftEngine = siftEngine
                            )
                        } else {
                            MemoryGraphScreen(
                                nodes = nodesList,
                                edges = edgesList,
                                onExportChatHistory = {
                                    lifecycleScope.launch {
                                        val msgs = database.memoryKeepDao().getAllStreamMessages()
                                        val jsonArr = org.json.JSONArray()
                                        for (m in msgs) {
                                            val obj = org.json.JSONObject().apply {
                                                put("messageId", m.messageId)
                                                put("sender", m.sender)
                                                put("content", m.content)
                                                put("timestamp", m.timestamp)
                                                put("attachmentUri", m.attachmentUri)
                                                put("attachmentType", m.attachmentType)
                                            }
                                            jsonArr.put(obj)
                                        }
                                        val jsonString = jsonArr.toString(4)
                                        val name = "kompanion_chat_history_${System.currentTimeMillis()}.json"
                                        val savedUri = saveStringToDownloads(jsonString, "application/json", name)
                                        if (savedUri != null) {
                                            android.widget.Toast.makeText(this@MainActivity, "Chat exported: $name", android.widget.Toast.LENGTH_LONG).show()
                                        } else {
                                            android.widget.Toast.makeText(this@MainActivity, "Failed to export chat", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onExportMemoryGraph = {
                                    lifecycleScope.launch {
                                        val nodes = database.memoryKeepDao().getAllNodes()
                                        val edges = database.memoryKeepDao().getAllEdges()
                                        val graphObj = org.json.JSONObject()
                                        val nodesArr = org.json.JSONArray()
                                        for (n in nodes) {
                                            val obj = org.json.JSONObject().apply {
                                                put("nodeId", n.nodeId)
                                                put("type", n.type)
                                                put("properties", org.json.JSONObject(n.propertiesJson))
                                                put("confidence", n.confidence)
                                                put("provenance", n.provenance)
                                                put("createdAt", n.createdAt)
                                                put("isPendingValidation", n.isPendingValidation)
                                            }
                                            nodesArr.put(obj)
                                        }
                                        val edgesArr = org.json.JSONArray()
                                        for (e in edges) {
                                            val obj = org.json.JSONObject().apply {
                                                put("edgeId", e.edgeId)
                                                put("fromNodeId", e.fromNodeId)
                                                put("toNodeId", e.toNodeId)
                                                put("type", e.type)
                                                put("confidence", e.confidence)
                                                put("provenance", e.provenance)
                                                put("createdAt", e.createdAt)
                                                put("isPendingValidation", e.isPendingValidation)
                                            }
                                            edgesArr.put(obj)
                                        }
                                        graphObj.put("nodes", nodesArr)
                                        graphObj.put("edges", edgesArr)
                                        val jsonString = graphObj.toString(4)
                                        val name = "kompanion_memory_graph_${System.currentTimeMillis()}.json"
                                        val savedUri = saveStringToDownloads(jsonString, "application/json", name)
                                        if (savedUri != null) {
                                            android.widget.Toast.makeText(this@MainActivity, "Graph exported: $name", android.widget.Toast.LENGTH_LONG).show()
                                        } else {
                                            android.widget.Toast.makeText(this@MainActivity, "Failed to export graph", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun loadAssets() {
        try {
            coreBeing = assets.open("core_being.txt").bufferedReader().use { it.readText() }
            val coreJsonStr = assets.open("core.json").bufferedReader().use { it.readText() }
            val json = JSONObject(coreJsonStr)
            
            val identity = json.optJSONObject("identity")
            companionName = identity?.optString("system_name", "Companion") ?: "Companion"

            val directivesArr = json.getJSONArray("directives")
            val sb = StringBuilder()
            for (i in 0 until directivesArr.length()) {
                sb.append("- ").append(directivesArr.getString(i)).append("\n")
            }
            coreDirectives = sb.toString()
        } catch (e: Exception) {
            companionName = "Companion"
            coreBeing = "I am a local-first companion AI."
            coreDirectives = "- Maintain a helpful, empathetic companion posture.\n"
        }
    }

    private fun buildSystemPrompt(recallContext: String): String {
        val sb = StringBuilder()
        sb.append("System Prompt:\n")
        sb.append("=== Core Being ===\n")
        sb.append("My name is ").append(companionName).append(".\n")
        sb.append(coreBeing).append("\n\n")
        sb.append("=== Directives ===\n").append(coreDirectives).append("\n")
        if (recallContext.isNotEmpty()) {
            sb.append("=== Retrieved Memory Recall ===\n").append(recallContext).append("\n")
        }
        return sb.toString()
    }

    // --- Multimodal Attachment Helpers ---

    private fun copyUriToCache(uri: android.net.Uri, displayName: String): File? {
        return try {
            val cacheFile = File(cacheDir, "attached_${System.currentTimeMillis()}_$displayName")
            val inputStream = contentResolver.openInputStream(uri) ?: return null
            val outputStream = FileOutputStream(cacheFile)
            inputStream.use { input ->
                outputStream.use { output ->
                    input.copyTo(output)
                }
            }
            cacheFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun readTextFromUri(uri: android.net.Uri): String? {
        return try {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                inputStream.bufferedReader().use { it.readText() }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun readTextFromCachedUri(uriStr: String): String? {
        return try {
            val file = File(android.net.Uri.parse(uriStr).path ?: return null)
            if (file.exists()) {
                file.readText()
            } else null
        } catch (e: Exception) {
            null
        }
    }

    private fun isTextType(mimeType: String?, uriString: String?): Boolean {
        if (mimeType != null && (mimeType.startsWith("text/") || mimeType == "application/json" || mimeType == "application/javascript" || mimeType == "application/xml")) {
            return true
        }
        val name = uriString?.lowercase() ?: return false
        return name.endsWith(".txt") || name.endsWith(".json") || name.endsWith(".csv") || 
               name.endsWith(".md") || name.endsWith(".log") || name.endsWith(".xml") ||
               name.endsWith(".kt") || name.endsWith(".java") || name.endsWith(".html") || name.endsWith(".css")
    }

    // --- MediaStore Download / Export Helpers ---

    private fun saveFileToDownloads(cachedFileUriStr: String, mimeType: String?, originalFileName: String): android.net.Uri? {
        val resolver = contentResolver
        val sourceUri = android.net.Uri.parse(cachedFileUriStr)
        val file = File(sourceUri.path ?: return null)
        if (!file.exists()) return null

        val contentValues = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, originalFileName)
            if (mimeType != null) {
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeType)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val collection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else {
            @Suppress("DEPRECATION")
            android.net.Uri.fromFile(File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), originalFileName))
        }

        return try {
            val uri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                resolver.insert(collection, contentValues)
            } else {
                collection
            }

            if (uri != null) {
                resolver.openOutputStream(uri)?.use { outputStream ->
                    file.inputStream().use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    contentValues.clear()
                    contentValues.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, contentValues, null, null)
                }
                uri
            } else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun saveStringToDownloads(text: String, mimeType: String, originalFileName: String): android.net.Uri? {
        val resolver = contentResolver
        val contentValues = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, originalFileName)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val collection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else {
            @Suppress("DEPRECATION")
            android.net.Uri.fromFile(File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), originalFileName))
        }

        return try {
            val uri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                resolver.insert(collection, contentValues)
            } else {
                collection
            }

            if (uri != null) {
                resolver.openOutputStream(uri)?.use { outputStream ->
                    outputStream.write(text.toByteArray())
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    contentValues.clear()
                    contentValues.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, contentValues, null, null)
                }
                uri
            } else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
