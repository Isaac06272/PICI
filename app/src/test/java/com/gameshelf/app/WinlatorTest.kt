package com.gameshelf.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WinlatorTest {

    @Test
    fun shortcutWeWriteIsReadBackLikeWinlatorReadsIt() {
        val text = Winlator.desktopContent(
            "com.winlator.cmod", "Hollow Knight", "D:\\Games\\Hollow Knight\\hollow_knight.exe", "hollow_knight.exe", 2,
        )
        // Exec line uses four backslashes per separator, as Winlator's own shortcuts do.
        assertTrue(text.contains("wine D:\\\\\\\\Games\\\\\\\\Hollow Knight\\\\\\\\hollow_knight.exe"))
        assertTrue(text.contains("Path=/data/data/com.winlator.cmod/files/imagefs/home/xuser/.wine/dosdevices/d:/Games/Hollow Knight\n"))
        val d = Winlator.readDesktop(text.lines(), "x")
        assertNotNull(d)
        assertEquals("Hollow Knight", d!!.name)
        assertEquals("D:\\Games\\Hollow Knight\\hollow_knight.exe", d.windowsPath)
        assertEquals(2, d.containerId)
    }

    @Test
    fun gameInTheRootOfDownload() {
        val text = Winlator.desktopContent("com.winlator.cmod", "Game", "D:\\game.exe", "game.exe", 1)
        assertTrue(text.contains("dosdevices/d:/\n"))
        assertEquals("D:\\game.exe", Winlator.readDesktop(text.lines(), "x")!!.windowsPath)
    }

    @Test
    fun readsAShortcutExportedFromWinlator() {
        val exported = listOf(
            "[Desktop Entry]",
            "Name=Celeste",
            "Exec=env WINEPREFIX=\"/data/data/com.winlator.cmod/files/imagefs/home/xuser/.wine\" wine C:\\\\\\\\Program Files\\\\\\\\Celeste\\\\\\\\Celeste.exe",
            "Type=Application",
            "",
            "[Extra Data]",
            "container_id=3",
        )
        val d = Winlator.readDesktop(exported, "x")!!
        assertEquals("Celeste", d.name)
        assertEquals("C:\\Program Files\\Celeste\\Celeste.exe", d.windowsPath)
        assertEquals(3, d.containerId)
    }

    @Test
    fun ignoresFilesThatAreNotWineShortcuts() {
        assertNull(Winlator.readDesktop(listOf("[Desktop Entry]", "Name=Firefox", "Exec=firefox %u"), "x"))
        assertNull(Winlator.readDesktop(listOf("hello"), "x"))
    }
}

class ScannerTest {

    private fun tmp(bytes: ByteArray): File =
        File.createTempFile("prog", ".exe").apply { writeBytes(bytes); deleteOnExit() }

    @Test
    fun tellsDosProgramsFromWindowsOnes() {
        // DOS: "MZ" header, no new-style header offset.
        assertTrue(GameScanner.isDosProgram(tmp(byteArrayOf('M'.code.toByte(), 'Z'.code.toByte()) + ByteArray(300))))
        // Windows: e_lfanew at 0x3C points to "PE\0\0".
        val pe = ByteArray(512)
        pe[0] = 'M'.code.toByte(); pe[1] = 'Z'.code.toByte()
        pe[0x3C] = 0x80.toByte()
        pe[0x80] = 'P'.code.toByte(); pe[0x81] = 'E'.code.toByte()
        assertFalse(GameScanner.isDosProgram(tmp(pe)))
        // DOS/4GW style ("LE" header) is still DOS.
        pe[0x80] = 'L'.code.toByte()
        assertTrue(GameScanner.isDosProgram(tmp(pe)))
        // Not an executable at all.
        assertFalse(GameScanner.isDosProgram(tmp(ByteArray(300))))
    }

    @Test
    fun cleansNames() {
        assertEquals("Pokemon - Emerald Version", GameScanner.cleanName("Pokemon - Emerald Version (USA, Europe) [!]"))
        assertEquals("Super Tilt Bro", GameScanner.cleanName("Super_Tilt_Bro"))
    }

    @Test
    fun picksScummvmContent() {
        val dir = kotlin.io.path.createTempDirectory("sky").toFile()
        File(dir, "readme.txt").writeText("hi")
        File(dir, "sub").mkdirs(); File(dir, "sub/deep.dat").writeText("x")
        File(dir, "SKY.DSK").writeText("data")
        assertEquals("SKY.DSK", GameScanner.scummvmContent(dir)?.name)
        File(dir, "sky.scummvm").writeText("sky")
        assertEquals("sky.scummvm", GameScanner.scummvmContent(dir)?.name)
        dir.deleteRecursively()
    }
}

class BoxArtMatcherTest {

    private val index = BoxArtMatcher.Index(
        listOf(
            "Legend of Zelda, The - The Minish Cap (Europe) (En,Fr,De,Es,It)",
            "Legend of Zelda, The - The Minish Cap (USA)",
            "Legend of Zelda, The - The Minish Cap (USA) (Demo) (Kiosk)",
            "Legend of Zelda, The - A Link to the Past _ Four Swords (USA)",
            "Pokemon - Emerald Version (USA, Europe)",
            "Pokemon - Emerald Version (USA, Europe) (Alternate)",
            "Pokemon - FireRed Version (USA)",
            "Pokemon - Ruby Version (USA)",
            "Mario _ Luigi - Superstar Saga (USA)",
            "Mario Kart - Super Circuit (USA)",
            "Metroid Fusion (USA)",
        )
    )

    private fun match(q: String) = BoxArtMatcher.best(listOf(q), index)

    @Test
    fun exactNoIntroNameIsUsedAsIs() {
        assertEquals("Metroid Fusion (USA)", match("Metroid Fusion (USA)"))
    }

    @Test
    fun findsCoversForEverydayFileNames() {
        assertEquals("Pokemon - Emerald Version (USA, Europe)", match("Pokemon Emerald"))
        assertEquals("Pokemon - FireRed Version (USA)", match("Pokemon Fire Red"))
        assertEquals("Pokemon - Ruby Version (USA)", match("pokemon_ruby"))
        assertEquals("Legend of Zelda, The - The Minish Cap (USA)", match("Zelda Minish Cap"))
        assertEquals("Legend of Zelda, The - The Minish Cap (USA)", match("The Legend of Zelda - The Minish Cap"))
        assertEquals("Mario _ Luigi - Superstar Saga (USA)", match("Mario & Luigi Superstar Saga"))
        assertEquals("Mario Kart - Super Circuit (USA)", match("mario kart super circuit"))
    }

    @Test
    fun noCoverRatherThanAWrongOne() {
        assertNull(match("Anguna"))
        assertNull(match("Varooom 3D"))
        assertNull(match("Mario"))
    }
}

class TouchLayoutsTest {
    @org.junit.Test
    fun encodeDecodeRoundTrip() {
        val m = mapOf("a" to Placement(0.8f, 0.7f, 1.2f), "dpad" to Placement(0.2f, 0.75f, 1f))
        org.junit.Assert.assertEquals(m, TouchLayouts.decode(TouchLayouts.encode(m)))
        org.junit.Assert.assertTrue(TouchLayouts.decode("").isEmpty())
        org.junit.Assert.assertTrue(TouchLayouts.decode("junk;x:1,2").isEmpty())
    }

    @org.junit.Test
    fun defaultsCoverEveryControlAndStayOnScreen() {
        for (layout in PadLayout.entries) for ((w, h, land) in listOf(Triple(411f, 914f, false), Triple(914f, 411f, true), Triple(360f, 640f, false))) {
            val d = TouchLayouts.defaults(layout, w, h, land)
            for (c in TouchLayouts.controls(layout)) {
                val p = d[c.id] ?: error("$layout missing ${c.id}")
                org.junit.Assert.assertTrue("$layout ${c.id} x=${p.x}", p.x in 0f..1f)
                org.junit.Assert.assertTrue("$layout ${c.id} y=${p.y}", p.y in 0f..1f)
            }
        }
    }
}
