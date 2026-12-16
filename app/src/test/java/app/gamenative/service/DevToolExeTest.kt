package app.gamenative.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevToolExeTest {

    @Test
    fun sourceSdkToolsAreNotGames() {
        assertTrue(SteamService.isDevTool("bin/qc_eyes.exe"))
        assertTrue(SteamService.isDevTool("bin\\hlmv.exe"))
        assertTrue(SteamService.isDevTool("bin/studiomdl.exe"))
    }

    @Test
    fun realGameExesAreKept() {
        assertFalse(SteamService.isDevTool("hl2.exe"))
        assertFalse(SteamService.isDevTool("portal2.exe"))
        assertFalse(SteamService.isDevTool("Balatro.exe"))
    }
}
