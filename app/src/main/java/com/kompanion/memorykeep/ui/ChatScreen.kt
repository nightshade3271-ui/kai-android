package com.kompanion.memorykeep.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kompanion.R
import com.kompanion.memorykeep.data.model.StreamMessage
import com.kompanion.memorykeep.service.SiftEngine
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    companionName: String,
    messages: List<StreamMessage>,
    onSendMessage: (String, Uri?, String?, String?) -> Unit,
    onTriggerConsolidate: () -> Unit,
    onDownloadAttachment: (StreamMessage) -> Unit,
    siftEngine: SiftEngine
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var textInput by remember { mutableStateOf("") }
    var classificationOutput by remember { mutableStateOf("") }

    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedMimeType by remember { mutableStateOf<String?>(null) }
    var selectedFileName by remember { mutableStateOf<String?>(null) }
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var showAttachmentOptions by remember { mutableStateOf(false) }

    // System Image Picker launcher
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedUri = uri
            selectedMimeType = context.contentResolver.getType(uri) ?: "image/png"
            selectedFileName = getFileNameFromUri(context, uri) ?: "image.png"
            try {
                selectedBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source)
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // System Document Picker launcher
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedUri = uri
            selectedMimeType = context.contentResolver.getType(uri) ?: "text/plain"
            selectedFileName = getFileNameFromUri(context, uri) ?: "document.txt"
            selectedBitmap = null // Reset bitmap for text documents
        }
    }

    // Attachment selection overlay
    if (showAttachmentOptions) {
        AlertDialog(
            onDismissRequest = { showAttachmentOptions = false },
            title = {
                Text(
                    text = "Attach File",
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showAttachmentOptions = false
                                imagePickerLauncher.launch("image/*")
                            }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = CoralRed)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Photo / Image (Multimodal)",
                            color = Color.White,
                            fontFamily = PlayfairDisplay,
                            fontSize = 14.sp
                        )
                    }
                    Divider(color = Color.DarkGray, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showAttachmentOptions = false
                                documentPickerLauncher.launch("*/*")
                            }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Create, contentDescription = null, tint = VividBlue)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Document / Text File",
                            color = Color.White,
                            fontFamily = PlayfairDisplay,
                            fontSize = 14.sp
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAttachmentOptions = false }) {
                    Text("Cancel", color = Color.Gray, fontFamily = PlayfairDisplay)
                }
            },
            containerColor = CardBg,
            modifier = Modifier.border(1.dp, CoralRed.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBg)
            .padding(16.dp)
    ) {
        // App Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.kompanion_logo),
                    contentDescription = "Kompanion Logo",
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.dp, CoralRed, CircleShape)
                        .padding(2.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = companionName,
                    fontSize = 24.sp,
                    fontFamily = PlayfairDisplay,
                    fontWeight = FontWeight.Bold,
                    style = LocalTextStyle.current.copy(
                        brush = Brush.horizontalGradient(listOf(VividBlue, CoralRed))
                    )
                )
            }

            Button(
                onClick = onTriggerConsolidate,
                colors = ButtonDefaults.buttonColors(containerColor = VividBlue.copy(alpha = 0.8f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.border(1.dp, CoralRed.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            ) {
                Text("Trigger Sidecar", fontSize = 11.sp, fontFamily = PlayfairDisplay, fontWeight = FontWeight.Bold)
            }
        }

        // Live Sift classification state
        if (classificationOutput.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .border(1.dp, Yellow.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = CardBg)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "SIFT Intake Classification:",
                        fontSize = 11.sp,
                        color = Color.LightGray,
                        fontFamily = PlayfairDisplay,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = classificationOutput,
                        fontSize = 13.sp,
                        color = Yellow,
                        fontFamily = PlayfairDisplay,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Message list
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { message ->
                val isUser = message.sender == "user"
                val align = if (isUser) Alignment.End else Alignment.Start
                val bubbleBg = if (isUser) VividBlue.copy(alpha = 0.7f) else CardBg

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = align
                ) {
                    Box(
                        modifier = Modifier
                            .clip(
                                RoundedCornerShape(
                                    topStart = 16.dp,
                                    topEnd = 16.dp,
                                    bottomStart = if (isUser) 16.dp else 4.dp,
                                    bottomEnd = if (isUser) 4.dp else 16.dp
                                )
                            )
                            .background(bubbleBg)
                            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
                            .padding(12.dp)
                            .widthIn(max = 280.dp)
                    ) {
                        Column {
                            // If message contains attachment, render it
                            if (message.attachmentUri != null && message.attachmentType != null) {
                                val isImg = message.attachmentType.startsWith("image/")
                                if (isImg) {
                                    Column(modifier = Modifier.padding(bottom = 6.dp)) {
                                        var bitmap by remember { mutableStateOf<Bitmap?>(null) }
                                        LaunchedEffect(message.attachmentUri) {
                                            try {
                                                val uri = Uri.parse(message.attachmentUri)
                                                val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                                                    ImageDecoder.decodeBitmap(source)
                                                } else {
                                                    @Suppress("DEPRECATION")
                                                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                                                }
                                                bitmap = decoded
                                            } catch (e: Exception) {
                                                e.printStackTrace()
                                            }
                                        }
                                        bitmap?.let {
                                            Image(
                                                bitmap = it.asImageBitmap(),
                                                contentDescription = "Attachment Image",
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(150.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Download Image",
                                            color = Yellow,
                                            fontSize = 11.sp,
                                            fontFamily = PlayfairDisplay,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .align(Alignment.End)
                                                .clickable { onDownloadAttachment(message) }
                                                .padding(4.dp)
                                        )
                                    }
                                } else {
                                    // Document Attachment UI
                                    val filename = message.attachmentUri.substringAfterLast("/", "document")
                                        .substringAfterLast("_", "document")
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.2f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 6.dp)
                                            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Info,
                                                contentDescription = "Document",
                                                tint = CoralRed,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = filename,
                                                    color = Color.White,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    fontFamily = PlayfairDisplay
                                                )
                                                Text(
                                                    text = "Text Document",
                                                    color = Color.LightGray,
                                                    fontSize = 10.sp,
                                                    fontFamily = PlayfairDisplay
                                                )
                                            }
                                            Text(
                                                text = "Save",
                                                color = Yellow,
                                                fontSize = 11.sp,
                                                fontFamily = PlayfairDisplay,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clickable { onDownloadAttachment(message) }
                                                    .padding(6.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = message.content,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontFamily = PlayfairDisplay
                            )
                        }
                    }
                    Text(
                        text = if (isUser) "You" else companionName,
                        fontSize = 10.sp,
                        color = Color.Gray,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        fontFamily = PlayfairDisplay
                    )
                }
            }
        }

        // Selected Attachment Preview Card (Image or Document)
        if (selectedUri != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .background(CardBg, RoundedCornerShape(12.dp))
                    .border(1.dp, VividBlue.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectedBitmap != null) {
                        Image(
                            bitmap = selectedBitmap!!.asImageBitmap(),
                            contentDescription = "Upload preview",
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .background(Color.Black.copy(alpha = 0.2f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Info, contentDescription = "File", tint = CoralRed)
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedFileName ?: "attached_file",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            fontFamily = PlayfairDisplay
                        )
                        Text(
                            text = if (selectedBitmap != null) "Image ready to analyze" else "Document content ready to parse",
                            color = Color.LightGray,
                            fontSize = 10.sp,
                            fontFamily = PlayfairDisplay
                        )
                    }
                    IconButton(onClick = {
                        selectedUri = null
                        selectedMimeType = null
                        selectedFileName = null
                        selectedBitmap = null
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.Gray)
                    }
                }
            }
        }

        // Input bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { showAttachmentOptions = true },
                modifier = Modifier
                    .background(CardBg, CircleShape)
                    .size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Attach Options",
                    tint = CoralRed
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp)),
                placeholder = { Text("Chat with $companionName...", color = Color.Gray, fontFamily = PlayfairDisplay) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VividBlue,
                    unfocusedBorderColor = Color.DarkGray,
                    focusedContainerColor = CardBg,
                    unfocusedContainerColor = CardBg
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (textInput.isNotBlank() || selectedUri != null) {
                        val input = textInput
                        val uri = selectedUri
                        val mime = selectedMimeType
                        val name = selectedFileName

                        textInput = ""
                        selectedUri = null
                        selectedMimeType = null
                        selectedFileName = null
                        selectedBitmap = null

                        coroutineScope.launch {
                            classificationOutput = siftEngine.processUserMessage(
                                content = input,
                                messageId = UUID.randomUUID().toString(),
                                attachmentUri = uri?.toString(),
                                attachmentType = mime
                            )
                        }

                        onSendMessage(input, uri, mime, name)
                    }
                })
            )

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = {
                    if (textInput.isNotBlank() || selectedUri != null) {
                        val input = textInput
                        val uri = selectedUri
                        val mime = selectedMimeType
                        val name = selectedFileName

                        textInput = ""
                        selectedUri = null
                        selectedMimeType = null
                        selectedFileName = null
                        selectedBitmap = null

                        coroutineScope.launch {
                            classificationOutput = siftEngine.processUserMessage(
                                content = input,
                                messageId = UUID.randomUUID().toString(),
                                attachmentUri = uri?.toString(),
                                attachmentType = mime
                            )
                        }

                        onSendMessage(input, uri, mime, name)
                    }
                },
                modifier = Modifier
                    .background(
                        brush = Brush.radialGradient(listOf(VividBlue, CoralRed)),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = "Send",
                    tint = Color.White
                )
            }
        }
    }
}

// Helper query function to retrieve file name from URI
private fun getFileNameFromUri(context: android.content.Context, uri: Uri): String? {
    var name: String? = null
    if (uri.scheme == "content") {
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    name = it.getString(index)
                }
            }
        }
    }
    if (name == null) {
        name = uri.path
        val cut = name?.lastIndexOf('/')
        if (cut != null && cut != -1) {
            name = name?.substring(cut + 1)
        }
    }
    return name
}
