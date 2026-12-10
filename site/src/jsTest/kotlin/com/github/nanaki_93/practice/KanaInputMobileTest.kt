package com.github.nanaki_93.practice

import com.github.nanaki_93.components.widgets.defaultKanaPadOpen
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KanaInputMobileTest {
    @Test
    fun kanaPadCollapsesOnPhoneWidthsAndOpensOnDesktop() {
        assertFalse(defaultKanaPadOpen(390))
        assertFalse(defaultKanaPadOpen(640))
        assertTrue(defaultKanaPadOpen(641))
        assertTrue(defaultKanaPadOpen(1024))
    }
}
