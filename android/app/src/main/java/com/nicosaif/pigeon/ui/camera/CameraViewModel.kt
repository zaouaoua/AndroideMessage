package com.nicosaif.pigeon.ui.camera

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.navigation.toRoute
import com.nicosaif.pigeon.data.repository.MessageRepository
import com.nicosaif.pigeon.ui.CameraRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class CameraViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val messageRepository: MessageRepository,
) : ViewModel() {

    private val conversationId = savedStateHandle.toRoute<CameraRoute>().conversationId

    private val _captured = MutableStateFlow<File?>(null)

    /** Photo prise, en attente de validation (Reprendre / Envoyer). */
    val captured: StateFlow<File?> = _captured.asStateFlow()

    fun newCaptureFile(): File =
        File(context.cacheDir.resolve("camera").apply { mkdirs() }, "${UUID.randomUUID()}.jpg")

    fun onCaptured(file: File) {
        _captured.value?.delete()
        _captured.value = file
    }

    fun retake() {
        _captured.value?.delete()
        _captured.value = null
    }

    /** Confie la photo au dépôt, qui la compresse puis l'envoie (et supprime l'original). */
    fun send() {
        val file = _captured.value ?: return
        _captured.value = null
        messageRepository.sendImage(conversationId, file)
    }

    override fun onCleared() {
        _captured.value?.delete()
    }
}
