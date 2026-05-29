package app.crisis.feature.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.crisis.R

@Composable
fun AttachmentBar(
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onDocumentClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        IconButton(onClick = onCameraClick) {
            Icon(Icons.Default.CameraAlt, contentDescription = stringResource(R.string.attach_camera))
        }
        IconButton(onClick = onGalleryClick) {
            Icon(Icons.Default.Image, contentDescription = stringResource(R.string.attach_gallery))
        }
        IconButton(onClick = onVoiceClick) {
            Icon(Icons.Default.Mic, contentDescription = stringResource(R.string.attach_voice))
        }
        IconButton(onClick = onDocumentClick) {
            Icon(Icons.Default.AttachFile, contentDescription = stringResource(R.string.attach_document))
        }
    }
}

@Composable
fun AttachmentPreviewStrip(
    attachments: List<Attachment>,
    onRemove: (Int) -> Unit,
) {
    if (attachments.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attachments.forEachIndexed { index, attachment ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (attachment) {
                        is Attachment.Image -> {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text("Photo", modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        is Attachment.Audio -> {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                            val seconds = attachment.durationMs / 1000
                            Text("0:${"%02d".format(seconds)}", modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        is Attachment.Document -> {
                            Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(attachment.name.take(12), modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    IconButton(onClick = { onRemove(index) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.attach_remove), modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}
