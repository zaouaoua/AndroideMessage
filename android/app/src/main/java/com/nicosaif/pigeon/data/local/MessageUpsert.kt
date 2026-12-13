package com.nicosaif.pigeon.data.local

/**
 * Logique pure de fusion des messages venant du serveur (réponse REST ou événement WebSocket)
 * avec le cache local. Un message est retrouvé par son id serveur, sinon par son `client_id` ;
 * la copie locale garde sa clé primaire et son fichier local, tout le reste vient du serveur.
 */
object MessageUpsert {

    fun merge(existing: MessageEntity?, incoming: MessageEntity): MessageEntity =
        if (existing == null) {
            incoming.copy(localId = 0, localStatus = LocalStatus.SENT)
        } else {
            incoming.copy(
                localId = existing.localId,
                localStatus = LocalStatus.SENT,
                localMediaPath = existing.localMediaPath ?: incoming.localMediaPath,
            )
        }

    /**
     * Applique une liste de messages serveur. Les fonctions passées en paramètre sont fournies
     * par le DAO (dans une transaction) ou par un faux stockage dans les tests.
     */
    suspend fun apply(
        incoming: List<MessageEntity>,
        findByServerId: suspend (Long) -> MessageEntity?,
        findByClientId: suspend (String) -> MessageEntity?,
        insert: suspend (MessageEntity) -> Unit,
        update: suspend (MessageEntity) -> Unit,
    ) {
        for (message in incoming) {
            val existing = message.serverId?.let { findByServerId(it) }
                ?: findByClientId(message.clientId)
            val merged = merge(existing, message)
            if (existing == null) insert(merged) else update(merged)
        }
    }
}
