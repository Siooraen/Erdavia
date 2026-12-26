package com.erdavia.util

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Only replace a file once its full contents have been written on the same filesystem. */
internal object AtomicFiles {

    fun replace(file: File, write: (File) -> Unit) {
        val target = file.toPath().toAbsolutePath()
        Files.createDirectories(target.parent)
        val temporary = Files.createTempFile(target.parent, ".${file.name}.", ".tmp")
        try {
            write(temporary.toFile())
            try {
                Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    fun writeText(file: File, text: String) = replace(file) { it.writeText(text, Charsets.UTF_8) }
}
