package com.maheshsharan.tel2what.ui.importpack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TelegramLinkTest {

    @Test
    fun parsesLinksSharedTextAndNames() {
        assertEquals("Cats_1", TelegramLink.packName("https://t.me/addstickers/Cats_1"))
        assertEquals("Cats_1", TelegramLink.packName("t.me/addstickers/Cats_1/"))
        assertEquals("Cats_1", TelegramLink.packName("Check this out! https://telegram.me/addstickers/Cats_1 lol"))
        assertEquals("Cats_1", TelegramLink.packName("tg://addstickers?set=Cats_1"))
        assertEquals("Cats_1", TelegramLink.packName("  Cats_1  "))
    }

    @Test
    fun rejectsNonPackInput() {
        assertNull(TelegramLink.packName(""))
        assertNull(TelegramLink.packName("https://example.com/addstickers/x"))
        assertNull(TelegramLink.packName("two words"))
        assertNull(TelegramLink.packName("../../etc/passwd"))
    }
}
