package com.revivelink

import com.revivelink.adb.FileListParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileListParserTest {

    @Test
    fun parse_standardToyboxLsOutput() {
        val output = """
            total 128
            -rw-rw---- 1 root every_app  1234 2026-01-01 10:00 notes.txt
            drwxrwx--x  2 root root    4096 2026-01-02 11:30 DCIM
            -rw------- 1 root root 10485760 2026-01-03 09:15 video long name.mp4
        """.trimIndent()

        val entries = FileListParser.parse(output)

        assertEquals(3, entries.size)
        assertEquals("DCIM", entries[1].name)
        assertTrue(entries[1].isDirectory)
        assertEquals(4096L, entries[1].sizeBytes)

        assertEquals("notes.txt", entries[0].name)
        assertFalse(entries[0].isDirectory)
        assertEquals(1234L, entries[0].sizeBytes)

        assertEquals("video long name.mp4", entries[2].name)
        assertEquals(10485760L, entries[2].sizeBytes)
    }

    @Test
    fun parse_symlinkArrowIsStripped() {
        val output = "lrwxrwxrwx  1 root root 21 2026-01-01 10:00 sdcard -> /storage/self/primary"
        val entries = FileListParser.parse(output)
        assertEquals(1, entries.size)
        assertEquals("sdcard", entries[0].name)
        assertTrue(entries[0].isSymlink)
        assertFalse(entries[0].isDirectory)
    }

    @Test
    fun parse_totalHeaderAndBlankLinesAreIgnored() {
        val entries = FileListParser.parse("total 0\n\n\ntotal 12\n")
        assertTrue(entries.isEmpty())
    }

    @Test
    fun parse_garbageIsIgnored() {
        val entries = FileListParser.parse("random text without columns\n12 34\nxx")
        assertTrue(entries.isEmpty())
    }

    @Test
    fun safePath_acceptsAbsoluteAndRejectsInjection() {
        assertTrue(FileListParser.isSafePath("/sdcard/DCIM"))
        assertTrue(FileListParser.isSafePath("/data/local/tmp"))
        assertFalse(FileListParser.isSafePath("sdcard"))
        assertFalse(FileListParser.isSafePath("/sdcard/; rm -rf /"))
        assertFalse(FileListParser.isSafePath("/sdcard/a & b"))
        assertFalse(FileListParser.isSafePath("/sdcard/`id`"))
        assertFalse(FileListParser.isSafePath("/sdcard/$(whoami)"))
        assertFalse(FileListParser.isSafePath(""))
    }
}
