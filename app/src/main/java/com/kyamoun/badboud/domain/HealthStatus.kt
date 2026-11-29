package com.kyamoun.badboud.domain

object HealthStatus {
    fun accepts(statusCode: Int, acceptStatus: String = "2xx-3xx"): Boolean = when (acceptStatus) {
        "any" -> statusCode in 100..599
        "2xx-3xx" -> statusCode in 200..399
        else -> false
    }

    fun parseStatusLine(line: String): Int? =
        Regex("^HTTP/\\d(?:\\.\\d)?\\s+(\\d{3})(?:\\s|$)", RegexOption.IGNORE_CASE)
            .find(line.trim())?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 100..599 }
}
