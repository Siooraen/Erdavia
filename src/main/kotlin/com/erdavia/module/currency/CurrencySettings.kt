package com.erdavia.module.currency

import com.erdavia.util.ConfigurationUtil.requiredBoolean
import com.erdavia.util.ConfigurationUtil.requiredLong
import com.erdavia.util.ConfigurationUtil.requiredString
import taboolib.module.configuration.Configuration

data class CurrencySettings(
    val enabled: Boolean,
    val defaultBalance: Long,
    val maximumBalance: Long,
    val displayName: String,
    val symbol: String,
) {
    companion object {
        fun from(config: Configuration): CurrencySettings {
            val defaultBalance = config.requiredLong("default-balance")
            val maximumBalance = config.requiredLong("maximum-balance")
            require(defaultBalance >= 0L) { "currency.yml default-balance must be non-negative." }
            require(maximumBalance > 0L) { "currency.yml maximum-balance must be positive." }
            require(defaultBalance <= maximumBalance) {
                "currency.yml default-balance must not exceed maximum-balance."
            }
            return CurrencySettings(
                enabled = config.requiredBoolean("enabled"),
                defaultBalance = defaultBalance,
                maximumBalance = maximumBalance,
                displayName = config.requiredString("display-name"),
                symbol = config.requiredString("symbol"),
            )
        }
    }
}
