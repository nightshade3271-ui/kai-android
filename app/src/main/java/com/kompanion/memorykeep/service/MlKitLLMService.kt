package com.kompanion.memorykeep.service

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.kompanion.memorykeep.data.model.StreamMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Real implementation integrating the genai-prompt ML Kit API.
 * Uses the local GenerativeModel to run Gemma / Gemini Nano on-device.
 */
class MlKitLLMService(context: Context) : LLMService {

    private var generativeModel = Generation.getClient()

    override suspend fun generateChatResponse(
        systemPrompt: String,
        messages: List<StreamMessage>,
        attachedImage: Bitmap?
    ): String = withContext(Dispatchers.IO) {
        val chatHistory = messages.joinToString("\n") { "${it.sender}: ${it.content}" }
        val prompt = "$systemPrompt\n\nConversation History:\n$chatHistory\n\ncompanion:"
        
        return@withContext try {
            val result = if (attachedImage != null) {
                // Multimodal prompt: text prompt and image Bitmap
                val request = GenerateContentRequest.builder(
                    ImagePart(attachedImage),
                    TextPart(prompt)
                ).build()
                generativeModel.generateContent(request)
            } else {
                generativeModel.generateContent(prompt)
            }
            result.candidates.firstOrNull()?.text ?: "I hear you. Let me know what we should discuss next."
        } catch (e: Exception) {
            "Error executing local model: ${e.localizedMessage}"
        }
    }

    override suspend fun classifyMessage(userMessageContent: String): String = withContext(Dispatchers.IO) {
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

        return@withContext try {
            val result = generativeModel.generateContent(prompt)
            val output = result.candidates.firstOrNull()?.text?.trim() ?: "TRANSIENT"
            if (output in listOf("TRANSIENT", "STRUCTURAL_NODE", "STRUCTURAL_EDGE", "DIRECTIVE_UPDATE", "PATTERN_SIGNAL", "IGNORE")) {
                output
            } else {
                "TRANSIENT"
            }
        } catch (e: Exception) {
            "TRANSIENT"
        }
    }

    override suspend fun extractGraphOperations(userMessageContent: String): String = withContext(Dispatchers.IO) {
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

        return@withContext try {
            val result = generativeModel.generateContent(prompt)
            result.candidates.firstOrNull()?.text?.trim() ?: "[]"
        } catch (e: Exception) {
            "[]"
        }
    }

    override suspend fun generateSessionSummary(messages: List<StreamMessage>): String = withContext(Dispatchers.IO) {
        val chatHistory = messages.joinToString("\n") { "${it.sender}: ${it.content}" }
        val prompt = """
            Summarize the key events, facts, and decisions discussed in this chat session in 2 concise sentences:
            $chatHistory
        """.trimIndent()

        return@withContext try {
            val result = generativeModel.generateContent(prompt)
            result.candidates.firstOrNull()?.text?.trim() ?: "Conversation consolidated."
        } catch (e: Exception) {
            "Session summary completed."
        }
    }

    override suspend fun synthesizeGraphPatterns(graphNodesJson: String, graphEdgesJson: String): List<String> = withContext(Dispatchers.IO) {
        val prompt = """
            Analyze the following memory graph nodes and find recurring themes or behavioral patterns.
            Nodes: $graphNodesJson
            Edges: $graphEdgesJson
            
            Output a JSON list of strings describing these patterns (e.g. ["User prefers morning tasks", "User has a consistent focus on strategy"]).
            Only return raw JSON. No markdown backticks.
        """.trimIndent()

        return@withContext try {
            val result = generativeModel.generateContent(prompt)
            val jsonText = result.candidates.firstOrNull()?.text?.trim() ?: "[]"
            val array = org.json.JSONArray(jsonText)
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
        generativeModel = Generation.getClient()
        System.gc()
    }
}
