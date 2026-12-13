package com.erdavia.core.module

/** A self-contained Erdavia feature with an explicit lifecycle. */
interface ErdaviaModule {

    val id: String

    fun enable()

    fun reload()

    fun disable()
}
