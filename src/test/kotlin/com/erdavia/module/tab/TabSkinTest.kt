package com.erdavia.module.tab

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TabSkinTest {

    @Test
    fun `gray avatar mode has a bundled signed MHF Stone texture`() {
        val decoded = String(Base64.getDecoder().decode(TabSkin.TEXTURE_VALUE))

        assertTrue(decoded.contains("MHF_Stone"))
        assertTrue(decoded.contains("a74ffa25371701f6907cda347e3acd448c48827c9fbdd740256c771317126a99"))
        assertTrue(TabSkin.TEXTURE_SIGNATURE.isNotBlank())
    }

    @Test
    fun `avatar mode defaults to client avatar and can opt into gray`() {
        assertEquals(TabAvatarMode.DEFAULT, TabAvatarMode.from(null))
        assertEquals(TabAvatarMode.DEFAULT, TabAvatarMode.from("default"))
        assertEquals(TabAvatarMode.GRAY, TabAvatarMode.from("gray"))
        assertFailsWith<IllegalStateException> { TabAvatarMode.from("unsupported") }
    }
}
