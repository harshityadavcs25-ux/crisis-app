package app.crisis.feature.chat

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.crisis.R
import java.io.File

/** Threshold in MB. Below this we warn the user that responses will be very slow. */
private const val LOW_RAM_THRESHOLD_MB = 4_000L

private fun isLowRamDevice(ctx: Context): Boolean {
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    val totalMb = info.totalMem / (1024 * 1024)
    return totalMb < LOW_RAM_THRESHOLD_MB
}

@Composable
fun ChatScreen(
    onOpenDownloads: () -> Unit,
    viewModel: ChatViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lowRam = remember { isLowRamDevice(context) }

    // Camera
    val cameraUri = remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        if (success) cameraUri.value?.let { uri ->
            val dir = File(context.cacheDir, AttachmentUtils.ATTACHMENTS_DIR)
            val file = dir.listFiles()?.maxByOrNull { it.lastModified() }
            file?.let { viewModel.addAttachment(Attachment.Image(uri, it.absolutePath)) }
        }
    }

    // Gallery
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        uri?.let {
            val path = copyToCache(context, it, Attachment.Type.IMAGE)
            if (path != null) viewModel.addAttachment(Attachment.Image(it, path))
        }
    }

    // Document
    val docLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let {
            val name = getFileName(context, it)
            val path = copyToCache(context, it, Attachment.Type.DOCUMENT, name)
            if (path != null) {
                val size = File(path).length()
                viewModel.addAttachment(Attachment.Document(it, path, name, size))
            }
        }
    }

    // Audio permission
    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.startRecording()
    }

    // Image viewer state
    var viewingImage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.refreshModelPresence() }

    if (!state.modelReady) {
        ModelMissingPane(onOpenDownloads = onOpenDownloads)
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.chat_warning),
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }

        if (lowRam) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.chat_low_ram_notice),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }

        val listState = rememberLazyListState()
        LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.text?.length) {
            if (state.messages.isNotEmpty()) {
                listState.animateScrollToItem(state.messages.lastIndex)
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            if (state.messages.isEmpty()) {
                ExamplesPane(onPick = { viewModel.send(it) })
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.messages) { msg ->
                        MessageBubble(msg, onImageClick = { viewingImage = it })
                    }
                }
            }
        }

        state.error?.let { errorMsg ->
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Text(
                    "Error: $errorMsg",
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }

        if (state.isRecording) {
            val recState by viewModel.recordingState.collectAsStateWithLifecycle()
            val elapsed = (recState as? RecordingState.Recording)?.elapsedMs ?: 0L
            VoiceRecordingPanel(
                elapsedMs = elapsed,
                onCancel = { viewModel.cancelRecording() },
                onSend = { viewModel.stopRecording() },
            )
        } else {
            Column {
                AttachmentPreviewStrip(
                    attachments = state.pendingAttachments,
                    onRemove = { viewModel.removeAttachment(it) },
                )
                ChatInput(
                    busy = state.busy,
                    hasAttachments = state.pendingAttachments.isNotEmpty(),
                    onSend = { viewModel.send(it) },
                    onCancel = { viewModel.cancel() },
                )
                AttachmentBar(
                    onCameraClick = {
                        val dir = File(context.cacheDir, AttachmentUtils.ATTACHMENTS_DIR).also { it.mkdirs() }
                        val file = File(dir, AttachmentUtils.generateFilename(Attachment.Type.IMAGE))
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        cameraUri.value = uri
                        cameraLauncher.launch(uri)
                    },
                    onGalleryClick = {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onVoiceClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            viewModel.startRecording()
                        } else {
                            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onDocumentClick = {
                        docLauncher.launch(arrayOf("application/pdf", "text/*"))
                    },
                )
            }
        }
    }

    viewingImage?.let { path ->
        ImageViewer(path = path, onDismiss = { viewingImage = null })
    }
}

@Composable
private fun ModelMissingPane(onOpenDownloads: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.chat_no_model_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = stringResource(R.string.chat_no_model_body),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(
            modifier = Modifier.padding(top = 16.dp),
            onClick = onOpenDownloads,
        ) { Text(stringResource(R.string.chat_open_downloads)) }
    }
}

@Composable
private fun ExamplesPane(onPick: (String) -> Unit) {
    val examples = listOf(
        stringResource(R.string.chat_example_water),
        stringResource(R.string.chat_example_bleeding),
        stringResource(R.string.chat_example_radiation),
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.chat_examples_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        examples.forEach { example ->
            FilledTonalButton(
                modifier = Modifier.padding(top = 12.dp).widthIn(min = 220.dp),
                onClick = { onPick(example) },
            ) { Text(example) }
        }
    }
}

@Composable
private fun MessageBubble(message: Message, onImageClick: (String) -> Unit = {}) {
    val isUser = message.role == Role.User
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Card(
            modifier = Modifier.widthIn(max = 320.dp),
            shape = RoundedCornerShape(
                topStart = 14.dp, topEnd = 14.dp,
                bottomStart = if (isUser) 14.dp else 2.dp,
                bottomEnd = if (isUser) 2.dp else 14.dp,
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (isUser)
                    MaterialTheme.colorScheme.primaryContainer
                else
                    MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                message.attachments.forEach { att ->
                    when (att) {
                        is Attachment.Image -> {
                            var bmp by remember(att.path) { mutableStateOf<ImageBitmap?>(null) }
                            LaunchedEffect(att.path) {
                                bmp = withContext(Dispatchers.IO) {
                                    runCatching {
                                        BitmapFactory.decodeFile(att.path)?.asImageBitmap()
                                    }.getOrNull()
                                }
                            }
                            bmp?.let {
                                Image(
                                    bitmap = it,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onImageClick(att.path) },
                                    contentScale = ContentScale.FillWidth,
                                )
                            }
                        }
                        is Attachment.Audio -> {
                            AudioPlayerBar(path = att.path, durationMs = att.durationMs)
                        }
                        is Attachment.Document -> {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.padding(vertical = 4.dp),
                            ) {
                                Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(att.name, modifier = Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                val display = if (message.inProgress && message.text.isEmpty())
                    stringResource(R.string.chat_thinking)
                else
                    message.text
                if (display.isNotEmpty()) {
                    Text(
                        text = display,
                        modifier = Modifier.padding(top = if (message.attachments.isNotEmpty()) 4.dp else 0.dp),
                        color = if (isUser)
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatInput(
    busy: Boolean,
    hasAttachments: Boolean = false,
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    Row(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f),
            enabled = !busy,
            placeholder = { Text(stringResource(R.string.chat_input_hint)) },
            maxLines = 4,
        )
        if (busy) {
            IconButton(onClick = onCancel) {
                Icon(
                    Icons.Default.Stop,
                    contentDescription = stringResource(R.string.chat_cancel),
                )
            }
        } else {
            IconButton(
                onClick = {
                    if (text.isNotBlank() || hasAttachments) {
                        onSend(text)
                        text = ""
                    }
                },
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.chat_send),
                )
            }
        }
    }
}
