package com.kompanion.memorykeep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kompanion.memorykeep.data.model.MemoryEdge
import com.kompanion.memorykeep.data.model.MemoryNode
import org.json.JSONObject

@Composable
fun MemoryGraphScreen(
    nodes: List<MemoryNode>,
    edges: List<MemoryEdge>,
    onExportChatHistory: () -> Unit,
    onExportMemoryGraph: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBg)
            .padding(16.dp)
    ) {
        // Section Header
        Text(
            text = "Memory Vault",
            fontSize = 24.sp,
            fontFamily = PlayfairDisplay,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Data Export Controls (Backup & Portability)
        Card(
            colors = CardDefaults.cardColors(containerColor = CardBg),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .border(1.dp, CoralRed.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Backup & Portability",
                    fontSize = 14.sp,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Download a copy of your companion data to local device storage.",
                    fontSize = 11.sp,
                    fontFamily = PlayfairDisplay,
                    color = Color.LightGray
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExportChatHistory,
                        colors = ButtonDefaults.buttonColors(containerColor = VividBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export Chat (.json)", fontSize = 11.sp, fontFamily = PlayfairDisplay, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onExportMemoryGraph,
                        colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export Graph (.json)", fontSize = 11.sp, fontFamily = PlayfairDisplay, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (nodes.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No memory nodes saved in the graph yet.",
                    color = Color.Gray,
                    fontFamily = PlayfairDisplay
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    Text(
                        text = "Graph Structure (${nodes.size} Nodes, ${edges.size} Edges)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.LightGray,
                        fontFamily = PlayfairDisplay
                    )
                }

                items(nodes) { node ->
                    val nodeColor = when (node.type) {
                        "Preference" -> VividBlue
                        "Project" -> CoralRed
                        "Event" -> Yellow
                        "Pattern" -> CoralRed
                        "Directive" -> VividBlue
                        else -> VividBlue
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = CardBg),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, nodeColor.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Node Type Tag
                                Box(
                                    modifier = Modifier
                                        .background(nodeColor.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                        .border(1.dp, nodeColor, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = node.type,
                                        color = nodeColor,
                                        fontSize = 11.sp,
                                        fontFamily = PlayfairDisplay,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                
                                // Confidence score indicator
                                Text(
                                    text = "Confidence: ${"%.2f".format(node.confidence)}",
                                    color = if (node.confidence >= 0.8) Color.Green else Color.Yellow,
                                    fontSize = 12.sp,
                                    fontFamily = PlayfairDisplay,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Properties description
                            val props = try {
                                val obj = JSONObject(node.propertiesJson)
                                obj.keys().asSequence().map { "$it: ${obj.get(it)}" }.joinToString("\n")
                            } catch (e: Exception) {
                                node.propertiesJson
                            }

                            Text(
                                text = props,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.Black.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                    .padding(8.dp)
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "Provenance: msg_${node.provenance.takeLast(6)}",
                                color = Color.Gray,
                                fontSize = 10.sp,
                                fontFamily = PlayfairDisplay
                            )
                        }
                    }
                }
            }
        }
    }
}
