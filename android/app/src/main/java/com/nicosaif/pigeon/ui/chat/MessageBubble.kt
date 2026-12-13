package com.nicosaif.pigeon.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.nicosaif.pigeon.R
import com.nicosaif.pigeon.data.local.LocalStatus
import com.nicosaif.pigeon.data.local.MessageEntity
import com.nicosaif.pigeon.data.local.MessageKind
import com.nicosaif.pigeon.media.AudioPlayer
import com.nicosaif.pigeon.util.Formatters

@Composable
fun MessageBubble(
    message: MessageEntity,
    isMine: Boolean,
    playback: AudioPlayer.State,
    imageModel: Any?,
    onRetry: () -> Unit,
    onImageClick: () -> Unit,
    onTogglePlayback: () -> Unit,
) {
    val failed = message.localStatus == LocalStatus.FAILED
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            val shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isMine) 16.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 16.dp,
            )
            Surface(
                shape = shape,
                color = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = if (failed) Modifier.clickable(onClick = onRetry) else Modifier,
            ) {
                when (message.kind) {
                    MessageKind.IMAGE -> AsyncImage(
                        model = imageModel,
                        contentDescription = stringResource(R.string.preview_photo),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(220.dp)
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.surfaceDim)
                            .clickable(onClick = if (failed) onRetry else onImageClick),
                    )
                    MessageKind.AUDIO -> AudioContent(message, playback, onTogglePlayback)
                    else -> Text(
                        text = message.text.orEmpty(),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    text = Formatters.time(message.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isMine && message.localStatus != LocalStatus.SENT) {
                    Spacer(Modifier.width(4.dp))
                    if (failed) {
                        Icon(
                            Icons.Filled.ErrorOutline,
                            contentDescription = stringResource(R.string.chat_status_failed),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(14.dp),
                        )
                    } else {
                        Icon(
                            Icons.Filled.Schedule,
                            contentDescription = stringResource(R.string.chat_status_pending),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            if (failed) {
                Text(
                    text = stringResource(R.string.chat_retry),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun AudioContent(
    message: MessageEntity,
    playback: AudioPlayer.State,
    onToggle: () -> Unit,
) {
    val active = playback.key == message.clientId
    val isPlaying = active && playback.isPlaying
    val total = if (active && playback.durationMs > 0) playback.durationMs else message.durationMs ?: 0
    val position = if (active) playback.positionMs else 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
    ) {
        IconButton(onClick = onToggle) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (isPlaying) R.string.chat_pause else R.string.chat_play),
            )
        }
        Column {
            LinearProgressIndicator(
                progress = { if (total > 0) (position.toFloat() / total).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.width(140.dp),
            )
            Spacer(Modifier.size(4.dp))
            Text(
                text = if (active && position > 0) Formatters.duration(position) else Formatters.duration(total),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
fun FullscreenImageDialog(model: Any, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss),
        ) {
            AsyncImage(
                model = model,
                contentDescription = stringResource(R.string.preview_photo),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding(),
            ) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = Color.White)
            }
        }
    }
}
