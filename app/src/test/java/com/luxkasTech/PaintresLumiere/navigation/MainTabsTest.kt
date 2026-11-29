package com.luxkasTech.PaintresLumiere.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainTabsTest {

    @Test
    fun `admins get the Admin tab`() {
        assertTrue(MainTab.Admin in mainTabsFor(isAdmin = true))
    }

    @Test
    fun `everyone else gets the same tabs without Admin`() {
        val tabs = mainTabsFor(isAdmin = false)
        assertFalse(MainTab.Admin in tabs)
        assertEquals(mainTabsFor(isAdmin = true) - MainTab.Admin, tabs)
    }
}
