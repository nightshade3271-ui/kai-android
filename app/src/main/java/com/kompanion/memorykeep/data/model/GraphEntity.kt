package com.kompanion.memorykeep.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "memory_nodes")
data class MemoryNode(
    @PrimaryKey val nodeId: String,
    val type: String, // Person, Event, Project, Claim, Preference, Pattern, Directive, Concept
    val propertiesJson: String, // JSON string for arbitrary properties
    val embeddingJson: String?, // Float list as JSON string for vector similarity
    val confidence: Double, // 0.0 to 1.0
    val provenance: String, // JSON describing source messageId, timestamp, etc.
    val createdAt: Long,
    val updatedAt: Long,
    val validFrom: Long?,
    val validTo: Long?,
    val isPendingValidation: Boolean = true // Flag for Sidecar pre-threshold evaluation
)

@Entity(tableName = "memory_edges")
data class MemoryEdge(
    @PrimaryKey val edgeId: String,
    val fromNodeId: String,
    val toNodeId: String,
    val type: String, // assigned_to, occurs_before, supports, contradicts, prefers, involves
    val weight: Double, // 0.0 to 1.0
    val confidence: Double, // 0.0 to 1.0
    val provenance: String, // JSON describing source
    val createdAt: Long,
    val validFrom: Long?,
    val validTo: Long?,
    val isPendingValidation: Boolean = true // Flag for Sidecar pre-threshold evaluation
)
