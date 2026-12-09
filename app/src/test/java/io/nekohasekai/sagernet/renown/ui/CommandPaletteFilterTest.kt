package io.nekohasekai.sagernet.renown.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandPaletteFilterTest {

    @Test
    fun filtersByMultiTokenFuzzyQuery() {
        val items = listOf(
            CommandPaletteDialog.PaletteItem("Frankfurt VLESS", "Profile · vless · Europe", "de frankfurt vless") {},
            CommandPaletteDialog.PaletteItem("Tokyo Hysteria", "Profile · hysteria · Asia", "jp tokyo hysteria") {},
            CommandPaletteDialog.PaletteItem("OTP Manager", "Navigate", "open otp totp") {},
        )

        val match = CommandPaletteDialog.filterItems(items, "vless europe")
        assertEquals(1, match.size)
        assertEquals("Frankfurt VLESS", match[0].title)

        val otp = CommandPaletteDialog.filterItems(items, "totp")
        assertEquals(1, otp.size)
        assertEquals("OTP Manager", otp[0].title)

        assertTrue(CommandPaletteDialog.filterItems(items, "nonexistent-xyz").isEmpty())
    }
}
