package com.nicosaif.pigeon.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nicosaif.pigeon.R
import com.nicosaif.pigeon.data.local.MessageKind

/** Texte d'aperçu d'un message : son texte, ou « 📷 Photo » / « 🎤 Message vocal ». */
@Composable
fun messagePreview(kind: String?, text: String?, fromMe: Boolean): String {
    val body = when (kind) {
        null -> return stringResource(R.string.conversations_no_message)
        MessageKind.IMAGE -> stringResource(R.string.preview_photo)
        MessageKind.AUDIO -> stringResource(R.string.preview_audio)
        else -> text.orEmpty()
    }
    return if (fromMe) stringResource(R.string.preview_from_me, body) else body
}
