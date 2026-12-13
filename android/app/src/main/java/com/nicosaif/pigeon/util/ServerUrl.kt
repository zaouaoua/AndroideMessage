package com.nicosaif.pigeon.util

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object ServerUrl {
    const val DEFAULT = "http://10.0.2.2:8000"

    /**
     * Normalise l'URL saisie : ajoute `http://` si le schéma manque et retire la barre finale.
     * Renvoie null si l'URL n'est pas une URL HTTP(S) valide.
     */
    fun normalize(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if ("://" in trimmed) trimmed else "http://$trimmed"
        val url = withScheme.toHttpUrlOrNull() ?: return null
        if (url.host.isBlank()) return null
        return url.toString().trimEnd('/')
    }

    /** URL complète d'un média à partir du chemin relatif `media_url` renvoyé par l'API. */
    fun resolve(baseUrl: String, relativePath: String): String =
        baseUrl.trimEnd('/') + "/" + relativePath.trimStart('/')
}
