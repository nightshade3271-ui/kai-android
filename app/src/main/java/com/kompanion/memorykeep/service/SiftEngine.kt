package com.kompanion.memorykeep.service

import com.kompanion.memorykeep.data.db.MemoryKeepDao
import com.kompanion.memorykeep.data.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class SiftEngine(
    private val dao: MemoryKeepDao,
    private val llmService: LLMService
) {

    /**
     * Process an inbound user message: Sift classification, node/edge candidacy proposal.
     * Main thread/fast loop.
     */
    suspend fun processUserMessage(
        content: String,
        messageId: String,
        attachmentUri: String? = null,
        attachmentType: String? = null,
        attachmentText: String? = null
    ): String {
        val timestamp = System.currentTimeMillis()

        // 1. Save user message to chat stream DB (preserving attachment info)
        val userMsg = StreamMessage(
            messageId = messageId,
            sender = "user",
            content = content,
            timestamp = timestamp,
            isReconciledDelta = false,
            isCandidateForGraph = false,
            attachmentUri = attachmentUri,
            attachmentType = attachmentType
        )
        dao.insertMessage(userMsg)

        // 2. Classify content via Sift (using merged text context if a document is attached)
        val siftingText = if (!attachmentText.isNullOrEmpty()) {
            "$content\n[Attached Document Context]:\n$attachmentText"
        } else {
            content
        }
        val classification = llmService.classifyMessage(siftingText)
        
        // 3. Perform routing
        when (classification) {
            "STRUCTURAL_NODE", "STRUCTURAL_EDGE", "PATTERN_SIGNAL" -> {
                // Flag stream message as candidate for sidecar retrospective review
                dao.insertMessage(userMsg.copy(isCandidateForGraph = true))
                
                // MAIN LLM Responsibility: Fast extraction of candidates.
                val opsJson = llmService.extractGraphOperations(siftingText)
                proposeGraphCandidacy(opsJson, messageId)
            }
            "DIRECTIVE_UPDATE" -> {
                // Directives are system updates, immediately stored as validated rules
                val randomId = UUID.randomUUID().toString()
                val node = MemoryNode(
                    nodeId = randomId,
                    type = "Directive",
                    propertiesJson = JSONObject().put("instruction", siftingText).toString(),
                    embeddingJson = null,
                    confidence = 1.0,
                    provenance = messageId,
                    createdAt = timestamp,
                    updatedAt = timestamp,
                    validFrom = timestamp,
                    validTo = null,
                    isPendingValidation = false // Directives are authoritative
                )
                dao.insertNode(node)
            }
        }

        return classification
    }

    /**
     * Propose nodes/edges as memory candidates. Tagged with isPendingValidation = true.
     */
    private suspend fun proposeGraphCandidacy(opsJson: String, provenanceMessageId: String) {
        val timestamp = System.currentTimeMillis()
        try {
            val arr = JSONArray(opsJson)
            for (i in 0 until arr.length()) {
                val opObj = arr.getJSONObject(i)
                val operation = opObj.optString("operation", "UPSERT_NODE")
                
                if (operation == "UPSERT_NODE") {
                    val type = opObj.getString("type")
                    val properties = opObj.getJSONObject("properties")
                    val initialConfidence = opObj.optDouble("confidence", 0.5)
                    val candidateNodeId = opObj.optString("nodeId", UUID.randomUUID().toString())

                    val node = MemoryNode(
                        nodeId = candidateNodeId,
                        type = type,
                        propertiesJson = properties.toString(),
                        embeddingJson = null,
                        confidence = initialConfidence,
                        provenance = provenanceMessageId,
                        createdAt = timestamp,
                        updatedAt = timestamp,
                        validFrom = timestamp,
                        validTo = null,
                        isPendingValidation = true
                    )
                    dao.insertNode(node)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Hybrid Retrieval: Retrieve context snippets from the graph layer.
     */
    suspend fun retrieveGraphRecallContext(query: String): String {
        val nodes = dao.getValidatedNodes()
        val edges = dao.getValidatedEdges()

        val keywords = query.lowercase().split(" ")
        val matchedNodes = nodes.filter { node ->
            val propertiesStr = node.propertiesJson.lowercase()
            keywords.any { keyword -> keyword.length > 3 && propertiesStr.contains(keyword) } && node.confidence >= 0.5
        }

        if (matchedNodes.isEmpty()) return ""

        val sb = StringBuilder()
        sb.append("Surfaced Memory Fragments:\n")
        
        for (node in matchedNodes) {
            val nodeProps = JSONObject(node.propertiesJson)
            val desc = nodeProps.optString("name", nodeProps.optString("description", nodeProps.optString("value", "Node")))
            sb.append("- ${node.type}: '$desc' (Confidence: ${"%.2f".format(node.confidence)})\n")
            
            val relatedEdges = edges.filter { it.fromNodeId == node.nodeId || it.toNodeId == node.nodeId }
            for (edge in relatedEdges) {
                val otherNodeId = if (edge.fromNodeId == node.nodeId) edge.toNodeId else edge.fromNodeId
                val otherNode = dao.getNodeById(otherNodeId)
                if (otherNode != null && !otherNode.isPendingValidation) {
                    val otherProps = JSONObject(otherNode.propertiesJson)
                    val otherDesc = otherProps.optString("name", otherProps.optString("description", otherProps.optString("value", "Related Node")))
                    sb.append("  * Relation: ${edge.type} -> $otherDesc\n")
                }
            }
        }
        return sb.toString()
    }
}
