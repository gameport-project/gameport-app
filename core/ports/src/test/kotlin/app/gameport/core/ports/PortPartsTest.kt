package app.gameport.core.ports

import app.gameport.core.ports.PortStand.ACTIVE
import app.gameport.core.ports.PortStand.DONE
import app.gameport.core.ports.PortStand.FAILED
import app.gameport.core.ports.PortStand.MISSING
import app.gameport.core.ports.PortStand.WAITING
import org.junit.Assert.assertEquals
import org.junit.Test

class PortPartsTest {
    private val one = mapOf("en" to "One")
    private val two = mapOf("en" to "Two")
    private val plan = PortPlan(app = true).with("one", one).with("two", two)

    private fun fetching(source: String) = PortInstallState.FetchingData("One", 1, 2, 0.5f, 1L, false, source)

    /** The app, the two games, then the placement. */
    private fun stands(plan: PortPlan, state: PortInstallState) = portParts(plan, state).map { it.stand }

    /** As the installer does: the last step is kept when the failure comes. */
    private fun failedAfter(plan: PortPlan, step: PortInstallState, error: PortError, game: Map<String, String>? = null) =
        stands(plan.copy(last = step), PortInstallState.Failed(error, game))

    @Test
    fun `the parts are the app, the games and their placement`() {
        val parts = portParts(plan, fetching("one"))
        assertEquals(PortPart.App(WAITING), parts[0])
        assertEquals(PortPart.Game("one", one, ACTIVE), parts[1])
        assertEquals(PortPart.Game("two", two, WAITING), parts[2])
        assertEquals(PortPart.Placing(WAITING), parts[3])
    }

    @Test
    fun `what is done stays done while the next part goes on`() {
        val fetched = plan.done("one").done("two")
        assertEquals(listOf(ACTIVE, DONE, DONE, WAITING), stands(fetched, PortInstallState.Installing()))
        assertEquals(listOf(DONE, DONE, DONE, ACTIVE), stands(fetched.copy(appDone = true), PortInstallState.PlacingData))
    }

    @Test
    fun `a game that did not come is said so`() {
        assertEquals(listOf(ACTIVE, DONE, MISSING, WAITING), stands(plan.done("one").missing("two"), PortInstallState.Checking))
    }

    @Test
    fun `a failure marks the part it is about`() {
        val resolving = PortInstallState.Resolving
        assertEquals(listOf(FAILED, WAITING, WAITING, WAITING), failedAfter(plan, resolving, PortError.NO_RELEASE))
        assertEquals(listOf(WAITING, FAILED, WAITING, WAITING), failedAfter(plan, resolving, PortError.NOT_SIGNED_IN))
        assertEquals(listOf(WAITING, DONE, FAILED, WAITING), failedAfter(plan.done("one"), fetching("two"), PortError.NOT_ENOUGH_SPACE))
        assertEquals(listOf(WAITING, DONE, FAILED, WAITING), failedAfter(plan.done("one"), fetching("one"), PortError.NOT_OWNED, two))
        assertEquals(listOf(FAILED, DONE, DONE, WAITING), failedAfter(plan.done("one").done("two"), PortInstallState.Installing(), PortError.NOT_CONFIRMED))
    }

    @Test
    fun `a port already installed has only its files`() {
        val files = PortPlan(app = false).with("one", one)
        assertEquals(listOf(ACTIVE, WAITING), stands(files, fetching("one")))
    }

    @Test
    fun `a copy of the player's files is its only part`() {
        val copy = PortPlan(app = false, copying = "one").with("one", one)
        assertEquals(listOf(PortPart.Game("one", one, ACTIVE)), portParts(copy, PortInstallState.CopyingData(0.2f)))
    }

    @Test
    fun `files only moved have the placement as their part`() {
        assertEquals(listOf(PortPart.Placing(ACTIVE)), portParts(PortPlan(app = false), PortInstallState.PlacingData))
    }
}
