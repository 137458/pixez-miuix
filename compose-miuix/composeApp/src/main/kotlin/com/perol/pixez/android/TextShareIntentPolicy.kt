package com.perol.pixez.android

/** Accepts text/plain MIME values with optional parameters, ignoring MIME case and surrounding whitespace. */
internal fun isTextPlainShareMimeType(mimeType: String?): Boolean =
    mimeType
        ?.substringBefore(';')
        ?.trim()
        ?.equals("text/plain", ignoreCase = true)
        ?: false
