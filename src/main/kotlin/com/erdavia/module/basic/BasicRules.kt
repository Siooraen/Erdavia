package com.erdavia.module.basic

import java.util.Locale

object BasicRules {

    /** A trailing '?' follows Cres semantics and performs a contains match. */
    fun matchesMaterial(materialName: String, patterns: Collection<String>): Boolean {
        val normalized = materialName.uppercase(Locale.ROOT)
        return patterns.any { pattern ->
            if (pattern.endsWith('?')) {
                pattern.dropLast(1) in normalized
            } else {
                pattern == normalized
            }
        }
    }

    fun commandName(message: String): String {
        return message.trim()
            .substringBefore(' ')
            .removePrefix("/")
            .lowercase(Locale.ROOT)
    }
}
