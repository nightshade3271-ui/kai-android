package com.kompanion.memorykeep.service

import android.graphics.Bitmap
import com.kompanion.memorykeep.data.model.StreamMessage

interface LLMService {
    /**
     * Generate companion's response, supporting optional multimodal bitmap attachment.
     */
    suspend fun generateChatResponse(
        systemPrompt: String,
        messages: List<StreamMessage>,
        attachedImage: Bitmap? = null
    ): String

    /**
     * Classify an incoming message content.
     */
    suspend fun classifyMessage(userMessageContent: String): String

    /**
     * Extract structured graph updates.
     */
    suspend fun extractGraphOperations(userMessageContent: String): String

    /**
     * Generate session summary.
     */
    suspend fun generateSessionSummary(messages: List<StreamMessage>): String

    /**
     * Synthesize graph patterns.
     */
    suspend fun synthesizeGraphPatterns(graphNodesJson: String, graphEdgesJson: String): List<String>

    /**
     * Reboot the reasoning engine context to release memory and prevent context saturation.
     */
    fun reboot()
}
