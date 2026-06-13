package com.kompanion.memorykeep.service

import android.graphics.Bitmap
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.kompanion.memorykeep.data.model.StreamMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.reduce
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Real implementation integrating the com.google.ai.edge.litertlm runtime.
 * Loads a .litertlm model file from a local path and executes inference.
 */
class LiteRTLmService(private val modelPath: String) : LLMService {

    private var engine: Engine? = null

    private suspend fun getInitializedEngine(): Engine = withContext(Dispatchers.IO) {
        var current = engine
        if (current == null) {
            val config = EngineConfig(modelPath = modelPath)
            current = Engine(config)
            current.initialize()
            engine = current
        }
        return@withContext current
    }

    private suspend fun runRawPrompt(prompt: String): String = withContext(Dispatchers.IO) {
        val activeEngine = getInitializedEngine()
        return@withContext try {
            activeEngine.createConversation().use { conversation ->
                conversation.sendMessageAsync(prompt)
                    .map { message ->
                        message.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                    }
                    .reduce { accumulator, chunk ->
                        accumulator + chunk
                    }
            }
        } catch (e: Exception) {
            "Error in LiteRT-LM inference: ${e.localizedMessage}"
        }
    }

    override suspend fun generateChatResponse(
        systemPrompt: String,
        messages: List<StreamMessage>,
        attachedImage: Bitmap?
    ): String {
        val chatHistory = messages.joinToString("\n") { "${it.sender}: ${it.content}" }
        val prompt = "$systemPrompt\n\nConversation History:\n$chatHistory\n\ncompanion:"
        
        // Multi-modal processing logic for LiteRT-LM if active
        // For standard local text, run prompt normally:
        return runRawPrompt(prompt)
    }

    override suspend fun classifyMessage(userMessageContent: String): String {
        val prompt = """
            You are a SIFT classification router.
            Classify the following user message into exactly one of these labels:
            - TRANSIENT (greetings, simple yes/no, filler talk)
            - STRUCTURAL_NODE (declaring a personal preference, a project, an event, or a concept)
            - STRUCTURAL_EDGE (declaring relationships between people, events, or projects)
            - DIRECTIVE_UPDATE (giving direct operational constraints or rules to the AI)
            - PATTERN_SIGNAL (identifying a recurring pattern of behavior)
            - IGNORE (noise)

            Message: "$userMessageContent"
            Output only the label word (e.g. STRUCTURAL_NODE), nothing else.
        """.trimIndent()
        
        val result = runRawPrompt(prompt).trim()
        return if (result in listOf("TRANSIENT", "STRUCTURAL_NODE", "STRUCTURAL_EDGE", "DIRECTIVE_UPDATE", "PATTERN_SIGNAL", "IGNORE")) {
            result
        } else {
            "TRANSIENT"
        }
    }

    override suspend fun extractGraphOperations(userMessageContent: String): String {
        val prompt = """
            Extract structural property graph mutations from this message: "$userMessageContent".
            Return a JSON array of actions containing nodes to upsert.
            Allowable node types: Person, Event, Project, Preference, Concept.
            
            JSON format:
            [
              {
                "operation": "UPSERT_NODE",
                "type": "Preference",
                "confidence": 0.9,
                "properties": {
                  "category": "color",
                  "value": "blue"
                }
              }
            ]

            Only output valid raw JSON. No markdown formatting, no backticks.
        """.trimIndent()
        return runRawPrompt(prompt)
    }

    override suspend fun generateSessionSummary(messages: List<StreamMessage>): String {
        val chatHistory = messages.joinToString("\n") { "${it.sender}: ${it.content}" }
        val prompt = """
            Summarize the key events, facts, and decisions discussed in this chat session in 2 concise sentences:
            $chatHistory
        """.trimIndent()
        return runRawPrompt(prompt).trim()
    }

    override suspend fun synthesizeGraphPatterns(graphNodesJson: String, graphEdgesJson: String): List<String> {
        val prompt = """
            Analyze the following memory graph nodes and find recurring themes or behavioral patterns.
            Nodes: $graphNodesJson
            Edges: $graphEdgesJson
            
            Output a JSON list of strings describing these patterns (e.g. ["User prefers morning tasks", "User has a consistent focus on strategy"]).
            Only return raw JSON. No markdown backticks.
        """.trimIndent()
        
        return try {
            val jsonText = runRawPrompt(prompt).trim()
            val array = JSONArray(jsonText)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                list.add(array.getString(i))
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    override fun reboot() {
        try {
            engine?.close()
            engine = null
            System.gc()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
