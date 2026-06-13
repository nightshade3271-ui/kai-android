package com.kompanion.memorykeep.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "stream_messages")
data class StreamMessage(
    @PrimaryKey val messageId: String,
    val sender: String, // "user" or "companion"
    val content: String,
    val timestamp: Long,
    val isReconciledDelta: Boolean = false,
    val isCandidateForGraph: Boolean = false,
    val attachmentUri: String? = null, // URI path of attached image/file
    val attachmentType: String? = null // MIME type: e.g. "image/*", "application/pdf"
)

@Entity(tableName = "constant_milestones")
data class ConstantMilestone(
    @PrimaryKey val milestoneId: String,
    val description: String,
    val timestamp: Long,
    val provenance: String
)
