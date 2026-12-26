package com.erdavia.util

import java.math.BigDecimal
import java.math.BigInteger

/** Shared numeric rules for TabooLib configuration and Bukkit persistence. No silent narrowing. */
internal object Numbers {
    fun long(value: Any?, path: String): Long {
        val result = when (value) {
            is Byte, is Short, is Int, is Long -> (value as Number).toLong()
            is BigInteger -> runCatching { value.longValueExact() }.getOrNull()
            is BigDecimal -> runCatching { value.longValueExact() }.getOrNull()
            is Float, is Double -> (value as Number).toDouble().takeIf {
                it.isFinite() && it >= Long.MIN_VALUE.toDouble() && it < -Long.MIN_VALUE.toDouble() && it % 1.0 == 0.0
            }?.toLong()
            else -> null
        }
        return requireNotNull(result) { "'$path' must be a whole number in the Long range." }
    }

    fun int(value: Any?, path: String): Int {
        val n = long(value, path)
        require(n in Int.MIN_VALUE..Int.MAX_VALUE) { "'$path' must be in the Int range." }
        return n.toInt()
    }

    fun finite(value: Any?, path: String): Double {
        val n = (value as? Number)?.toDouble()
        require(n != null && n.isFinite()) { "'$path' must be a finite number." }
        return n
    }
}
