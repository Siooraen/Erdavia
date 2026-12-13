package com.erdavia.module.player

import java.util.Locale

/**
 * Reserved class IDs. This enum is deliberately behavior-free until the
 * dedicated Class module is implemented.
 */
enum class PlayerClass {
    MAGE,
    ASSASSIN,
    WARRIOR,
    ARCHER,
    SHAMAN;

    val id: String
        get() = name

    companion object {
        fun parse(value: String): PlayerClass {
            val normalized = value.trim().uppercase(Locale.ROOT)
            return entries.firstOrNull { it.id == normalized }
                ?: error("Unknown player class '$value'.")
        }
    }
}
