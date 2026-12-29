package app.gameport.core.install

import android.content.pm.PackageInstaller
import app.gameport.core.install.PackageGateway.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallOutcomeTest {
    @Test
    fun `a conflict keeps Android's own message, and the line of the report shows it`() {
        val message = "INSTALL_FAILED_DUPLICATE_PERMISSION: Package com.example.game attempting to redeclare permission com.example.P already owned by com.example.other"
        val outcome = Outcome.of(PackageInstaller.STATUS_FAILURE_CONFLICT, message)
        assertEquals(Outcome.Conflict(message), outcome)
        assertTrue("$outcome".contains(message))
    }

    @Test
    fun `a conflict without a message is still a conflict`() {
        assertEquals(Outcome.Conflict(null), Outcome.of(PackageInstaller.STATUS_FAILURE_CONFLICT, null))
    }

    @Test
    fun `the line of the report tells the message, the other package, the user and what the system knows of the game`() {
        val outcome = Outcome.of(PackageInstaller.STATUS_FAILURE_CONFLICT, "INSTALL_FAILED_UPDATE_INCOMPATIBLE", "com.example.other") as Outcome.Conflict
        assertEquals(
            "install: refused by the system for a conflict: INSTALL_FAILED_UPDATE_INCOMPATIBLE, other package com.example.other, Android user 10, com.example.game is not seen by this user, known when removed packages are asked for too, with an app number",
            conflictNote(outcome, 10, PackageGateway.Presence("com.example.game", seen = false, known = true, hasUid = true)),
        )
        assertEquals("install: refused by the system for a conflict: it gave no reason, Android user 0", conflictNote(Outcome.Conflict(null), 0, null))
    }

    @Test
    fun `the other answers are read as before`() {
        assertEquals(Outcome.Success, Outcome.of(PackageInstaller.STATUS_SUCCESS, null))
        assertEquals(Outcome.Cancelled, Outcome.of(PackageInstaller.STATUS_FAILURE_ABORTED, "INSTALL_FAILED_ABORTED"))
        assertEquals(Outcome.Failure("no space"), Outcome.of(PackageInstaller.STATUS_FAILURE_STORAGE, "no space"))
        assertEquals(Outcome.Failure(null), Outcome.of(PackageInstaller.STATUS_FAILURE, null))
    }
}
