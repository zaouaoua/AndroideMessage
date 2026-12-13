package com.nicosaif.pigeon.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nicosaif.pigeon.R
import com.nicosaif.pigeon.util.Formatters
import kotlinx.coroutines.CancellationException

/** Barre de saisie : caméra, champ texte, puis bouton Envoyer ou micro à appui maintenu. */
@Composable
fun ChatInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    recording: RecordingState,
    onSend: () -> Unit,
    onCamera: () -> Unit,
    onMicPress: () -> Boolean,
    onMicSlide: (Boolean) -> Unit,
    onMicRelease: (Boolean) -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (recording.isRecording) {
                Row(
                    modifier = Modifier.weight(1f).height(56.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Filled.FiberManualRecord,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(Formatters.duration(recording.elapsedMs), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(
                            if (recording.willCancel) R.string.chat_release_to_cancel else R.string.chat_slide_to_cancel,
                        ),
                        color = if (recording.willCancel) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                    )
                }
            } else {
                IconButton(onClick = onCamera) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = stringResource(R.string.chat_take_photo))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    placeholder = { Text(stringResource(R.string.chat_hint)) },
                    maxLines = 5,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.width(6.dp))
            if (text.isNotBlank() && !recording.isRecording) {
                FilledIconButton(onClick = onSend, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chat_send))
                }
            } else {
                MicButton(
                    isRecording = recording.isRecording,
                    onPress = onMicPress,
                    onSlide = onMicSlide,
                    onRelease = onMicRelease,
                )
            }
        }
    }
}

/**
 * Bouton micro à appui maintenu : l'enregistrement démarre à l'appui, s'envoie au relâchement,
 * et s'annule si le doigt glisse vers la gauche au-delà du seuil.
 */
@Composable
private fun MicButton(
    isRecording: Boolean,
    onPress: () -> Boolean,
    onSlide: (Boolean) -> Unit,
    onRelease: (Boolean) -> Unit,
) {
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnSlide by rememberUpdatedState(onSlide)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val cancelThresholdPx = with(LocalDensity.current) { CANCEL_THRESHOLD.toPx() }
    val description = stringResource(R.string.chat_record_voice)

    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    if (!currentOnPress()) return@awaitEachGesture
                    var willCancel = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val slideToCancel = change.position.x - down.position.x < -cancelThresholdPx
                            if (slideToCancel != willCancel) {
                                willCancel = slideToCancel
                                currentOnSlide(willCancel)
                            }
                            change.consume()
                        }
                    } catch (e: CancellationException) {
                        currentOnRelease(true)
                        throw e
                    }
                    currentOnRelease(willCancel)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Mic,
            contentDescription = null,
            tint = if (isRecording) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
        )
    }
}

private val CANCEL_THRESHOLD = 96.dp
