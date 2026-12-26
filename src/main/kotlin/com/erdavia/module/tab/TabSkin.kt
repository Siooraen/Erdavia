package com.erdavia.module.tab

enum class TabAvatarMode {
    DEFAULT,
    GRAY;

    companion object {
        fun from(value: Any?): TabAvatarMode {
            if (value == null) return DEFAULT
            require(value is String) { "synthetic-avatar must be 'default' or 'gray'." }
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?: error("synthetic-avatar must be 'default' or 'gray', but was '$value'.")
        }
    }
}

/** Signed texture placeholder used when `synthetic-avatar` is set to `gray`. */
internal object TabSkin {

    const val TEXTURE_VALUE = "ewogICJ0aW1lc3RhbXAiIDogMTc4OTk2MDAyMTgwMSwKICAicHJvZmlsZUlkIiA6ICJlY2ZjMzY0MGY2MDE0MDZjOWY5ZjFmODU3ZmM3NmY5ZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJNSEZfU3RvbmUiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTc0ZmZhMjUzNzE3MDFmNjkwN2NkYTM0N2UzYWNkNDQ4YzQ4ODI3YzlmYmRkNzQwMjU2Yzc3MTMxNzEyNmE5OSIKICAgIH0KICB9Cn0="
    const val TEXTURE_SIGNATURE = "b0daykliGm6M7T9HNJngdPkgCQaxJmSbKj7N5l1rrsUaVzFDwYiRO1X7L5x5qrCpTxVT40rwKuuEG/ZlMEyVhs0oVhSpACfHp+hHuwZGf/GDpbWnXGX9GZEbSqKfGrw6WUltd5OtbFzQRG91fVuWM4qsvMSNzsHNtnjSL2EnWSnA06DFdc9ZWme6TgTN/2Vev+5t329My8jyyeJeJLIc+PS988tAl2+cEIEHhKBsLwC8DCi8kVU09ZgPjc+ghBWbtIdODDSXQsGs9LjjUWx03FPoGnrQd+Gm5uEohVVcWUqc5rD2tDbMb23LGDFKox1D2ZFRfuFuVhyEd7cM/MBjgstBAnQi4RpMm1Fg3fnWovBeCFBHchzRHa+0x29Cxgb1gnPmrROOke3Xf6B6Yv4EJzOaUM4yO7OG32IuT0jJjtV/lRJr4ucpDuXRg6ZGhdDuxyCmmByD/FHsYgAynOYAwLLnH3wgSqnd+yPcOYm1rrxOSxH5ggmScmYTIytdCmM5skxwTmXcaXWd6VOnGmCm0TNEDQhsdaKELSvr1djRDQ9K8cp065wyH9kpvSQbDGxxVwZkT5wnHaYFGC1RVY/sB+JBfVlybPHagNNqQOjVMYAejFVLe9++ianT2ZVTdae/N0MxD6SgnbOi1W1brPwaNMB79LcnQQFfh6K7XlrU9lE="
}
