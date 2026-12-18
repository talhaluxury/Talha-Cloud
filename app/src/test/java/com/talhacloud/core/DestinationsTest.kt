package com.talhacloud.core

import com.talhacloud.core.navigation.TopLevelDestination
import com.talhacloud.core.navigation.topLevelDestinations
import org.junit.Assert.assertEquals
import org.junit.Test

class DestinationsTest {
    @Test
    fun bottomBar_hasFourTabsInOrder() {
        assertEquals(
            listOf(TopLevelDestination.Home, TopLevelDestination.Backup, TopLevelDestination.Files, TopLevelDestination.Settings),
            topLevelDestinations,
        )
    }

    @Test
    fun routes_areUnique() {
        assertEquals(4, topLevelDestinations.map { it.route }.toSet().size)
    }
}
