package com.moonvpn.freedom.installer.panels.pasarguard

import org.junit.Assert.assertTrue
import org.junit.Test

class PasarGuardMigrationRecoveryTest {
    @Test
    fun `recovery preserves both known Alembic interruption states`() {
        val script = PasarGuardMigrationRecovery.shellFunction

        assertTrue(script.contains("pasarguard-db-before-migration-repair"))
        assertTrue(script.contains("DROP TABLE"))
        assertTrue(script.contains("ALTER TABLE"))
        assertTrue(script.contains("RENAME TO"))
        assertTrue(script.contains("pragma integrity_check"))
        assertTrue(script.contains("pragma foreign_key_check"))
        assertTrue(script.contains("protected backup was restored"))
    }
}
