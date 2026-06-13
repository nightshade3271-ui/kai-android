package com.kompanion.memorykeep.data.db

import androidx.room.*
import com.kompanion.memorykeep.data.model.*
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryKeepDao {

    // --- Nodes ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNode(node: MemoryNode)

    @Query("SELECT * FROM memory_nodes WHERE nodeId = :nodeId")
    suspend fun getNodeById(nodeId: String): MemoryNode?

    @Query("SELECT * FROM memory_nodes")
    suspend fun getAllNodes(): List<MemoryNode>

    @Query("SELECT * FROM memory_nodes WHERE isPendingValidation = 0")
    suspend fun getValidatedNodes(): List<MemoryNode>

    @Query("SELECT * FROM memory_nodes WHERE isPendingValidation = 1")
    suspend fun getUnvalidatedNodes(): List<MemoryNode>

    @Delete
    suspend fun deleteNode(node: MemoryNode)

    // --- Edges ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEdge(edge: MemoryEdge)

    @Query("SELECT * FROM memory_edges WHERE fromNodeId = :nodeId OR toNodeId = :nodeId")
    suspend fun getEdgesForNode(nodeId: String): List<MemoryEdge>

    @Query("SELECT * FROM memory_edges")
    suspend fun getAllEdges(): List<MemoryEdge>

    @Query("SELECT * FROM memory_edges WHERE isPendingValidation = 0")
    suspend fun getValidatedEdges(): List<MemoryEdge>

    @Query("SELECT * FROM memory_edges WHERE isPendingValidation = 1")
    suspend fun getUnvalidatedEdges(): List<MemoryEdge>

    @Delete
    suspend fun deleteEdge(edge: MemoryEdge)

    // --- Stream Messages ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: StreamMessage)

    @Query("SELECT * FROM stream_messages ORDER BY timestamp ASC")
    fun getStreamMessagesFlow(): Flow<List<StreamMessage>>

    @Query("SELECT * FROM stream_messages ORDER BY timestamp ASC")
    suspend fun getAllStreamMessages(): List<StreamMessage>

    @Query("SELECT * FROM stream_messages WHERE isReconciledDelta = 1 ORDER BY timestamp ASC")
    suspend fun getPendingDeltaMessages(): List<StreamMessage>

    @Query("UPDATE stream_messages SET isReconciledDelta = 0 WHERE isReconciledDelta = 1")
    suspend fun clearPendingDeltas()

    @Query("DELETE FROM stream_messages")
    suspend fun clearStream()

    // --- Constants ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConstant(constant: ConstantMilestone)

    @Query("SELECT * FROM constant_milestones ORDER BY timestamp DESC")
    suspend fun getAllConstants(): List<ConstantMilestone>
}
