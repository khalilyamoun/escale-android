package com.kyamoun.escale.domain

import java.net.URI

/** Resolve a server-supplied redirect or icon against the site the user entered. */
internal fun resolveOnOrigin(base: String, reference: String): String? {
    val origin = probeOrigin(base) ?: return null
    val resolved = runCatching { URI(base).resolve(reference) }.getOrNull() ?: return null
    return resolved.toString().takeIf { probeOrigin(it) == origin }
}
