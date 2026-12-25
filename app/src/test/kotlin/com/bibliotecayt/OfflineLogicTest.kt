package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class OfflineLogicTest {
    private val all = listOf("home", "search", "library", "lists", "config")

    @Test fun onlineNeverChangesTheStartTab() {
        assertEquals("home", offlineStartKey("home", all, true))
        assertEquals("search", offlineStartKey("search", all, true))
    }

    @Test fun offlineMovesOnlineOnlyTabsToLists() {
        assertEquals("lists", offlineStartKey("home", all, false))
        assertEquals("lists", offlineStartKey("search", all, false))
    }

    @Test fun offlineKeepsTabsThatWorkWithoutInternet() {
        assertEquals("library", offlineStartKey("library", all, false))
        assertEquals("config", offlineStartKey("config", all, false))
    }

    @Test fun fallsBackToLibraryWhenListsIsHidden() {
        assertEquals("library", offlineStartKey("home", listOf("home", "library"), false))
        assertEquals("home", offlineStartKey("home", listOf("home", "config"), false))
    }

    @Test fun onlyListsOpensTheDownloadedList() {
        assertTrue(opensDownloadedList("lists")); assertFalse(opensDownloadedList("library"))
    }
}
