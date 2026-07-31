package com.moonvpn.freedom.migration

import com.moonvpn.freedom.installer.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupInspectorTest {
    @Test
    fun detectsSQLiteByMagicBytesNotExtension() {
        val bytes = "SQLite format 3\u0000more-data".toByteArray()
        val result = BackupInspector.inspect("database.bin", bytes.size.toLong(),
            ByteArrayInputStream(bytes))
        assertTrue(result.valid)
        assertEquals(BackupKind.SQLITE, result.kind)
        assertEquals(PanelType.MARZBAN, result.detectedPanel)
    }

    @Test
    fun rejectsUnknownContentAndOversizedFiles() {
        assertFalse(BackupInspector.inspect("bad.exe", 3,
            ByteArrayInputStream(byteArrayOf(1, 2, 3))).valid)
        assertFalse(BackupInspector.inspect("huge.zip", BackupInspector.MAX_SIZE_BYTES + 1,
            ByteArrayInputStream(byteArrayOf(0x50, 0x4b))).valid)
    }
}
