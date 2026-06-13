package com.kompanion.memorykeep.worker

import com.kompanion.memorykeep.data.db.MemoryKeepDao
import com.kompanion.memorykeep.data.model.MemoryNode
import com.kompanion.memorykeep.data.model.StreamMessage
import com.kompanion.memorykeep.service.LLMService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ContinuityOrchestrator(
    private val dao: MemoryKeepDao,
    private val llmService: LLMService
) {

    /**
     * Executes the asynchronous pre-threshold continuity processing.
     * Evaluates Sift memory candidates, resolves reinforcement & contradictions,
     * applies decay, and reconciles delta events before rebooting the main LLM.
     */
    suspend fun consolidateStream() = withContext(Dispatchers.IO) {
        val timestamp = System.currentTimeMillis()
        
        val messagesSnapshot = dao.getAllStreamMessages()
        if (messagesSnapshot.isEmpty()) return@withContext

        // 1. Evaluate memory candidates already selected by Sift
        val unvalidatedNodes = dao.getUnvalidatedNodes()
        val validatedNodes = dao.getValidatedNodes()
        
        for (candidate in unvalidatedNodes) {
            evaluateAndFinalizeCandidate(candidate, validatedNodes)
        }

        // 2. Perform retrospective pattern analysis
        val nodes = dao.getValidatedNodes()
        val edges = dao.getAllEdges()
        
        val nodesJson = JSONArray(nodes.map { it.propertiesJson }).toString()
        val edgesJson = JSONArray(edges.map { "{from: '${it.fromNodeId}', to: '${it.toNodeId}', type: '${it.type}'}" }).toString()
        
        val synthesizedPatterns = llmService.synthesizeGraphPatterns(nodesJson, edgesJson)
        
        for (pattern in synthesizedPatterns) {
            val patternNodeId = UUID.randomUUID().toString()
            val patternNode = MemoryNode(
                nodeId = patternNodeId,
                type = "Pattern",
                propertiesJson = JSONObject().put("description", pattern).toString(),
                embeddingJson = null,
                confidence = 0.85,
                provenance = "sidecar_retrospective",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                validFrom = System.currentTimeMillis(),
                validTo = null,
                isPendingValidation = false
            )
            dao.insertNode(patternNode)
        }

        // 3. Apply confidence decay across standard graph memories (excludes directives and patterns)
        for (node in nodes) {
            if (node.type != "Directive" && node.type != "Pattern" && node.confidence > 0.0) {
                val decayedConfidence = maxOf(0.0, node.confidence - 0.05)
                dao.insertNode(node.copy(
                    confidence = decayedConfidence,
                    updatedAt = System.currentTimeMillis()
                ))
            }
        }

        // 4. Generate summary package and re-seed stream
        val summary = llmService.generateSessionSummary(messagesSnapshot)
        dao.clearStream()

        val summaryMessage = StreamMessage(
            messageId = UUID.randomUUID().toString(),
            sender = "companion",
            content = "[Continuity Summary]: $summary",
            timestamp = timestamp,
            isReconciledDelta = false,
            isCandidateForGraph = false
        )
        dao.insertMessage(summaryMessage)

        // 5. Delta reconciliation
        val deltaMessages = dao.getPendingDeltaMessages()
        if (deltaMessages.isNotEmpty()) {
            for (delta in deltaMessages) {
                dao.insertMessage(delta.copy(isReconciledDelta = false))
            }
            dao.clearPendingDeltas()
        }

        // 6. REBOOT SIDECAR CONTEXT
        llmService.reboot()
    }

    /**
     * Sidecar evaluates the proposed candidate against existing validated nodes.
     * Handles Reinforcement and Contradictions before writing permanently to the graph.
     */
    private suspend fun evaluateAndFinalizeCandidate(candidate: MemoryNode, validatedNodes: List<MemoryNode>) {
        val timestamp = System.currentTimeMillis()
        var match: MemoryNode? = null
        var isContradictory = false

        val candidateProps = JSONObject(candidate.propertiesJson)

        for (node in validatedNodes) {
            if (node.type == candidate.type) {
                val nodeProps = JSONObject(node.propertiesJson)
                if (nodeProps.toString() == candidateProps.toString()) {
                    match = node
                    break
                }
                val intersectingKeys = nodeProps.keys().asSequence().filter { candidateProps.has(it) }
                for (key in intersectingKeys) {
                    if (nodeProps.get(key) != candidateProps.get(key)) {
                        isContradictory = true
                    }
                }
            }
        }

        if (match != null) {
            dao.deleteNode(candidate)
            val reinforcedConfidence = minOf(1.0, match.confidence + 0.1)
            dao.insertNode(match.copy(
                confidence = reinforcedConfidence,
                updatedAt = timestamp
            ))
        } else {
            val finalConfidence = if (isContradictory) 0.5 else candidate.confidence
            dao.insertNode(candidate.copy(
                isPendingValidation = false,
                confidence = finalConfidence,
                updatedAt = timestamp
            ))
        }
    }

    /**
     * Sidecar Reboot Resilience: Reloads and processes any missed events or crashes.
     */
    suspend fun recoverPendingConsolidations() = withContext(Dispatchers.IO) {
        val unvalidated = dao.getUnvalidatedNodes()
        if (unvalidated.isNotEmpty()) {
            val validated = dao.getValidatedNodes()
            for (node in unvalidated) {
                evaluateAndFinalizeCandidate(node, validated)
            }
            dao.clearPendingDeltas()
            llmService.reboot()
        }
    }
}
