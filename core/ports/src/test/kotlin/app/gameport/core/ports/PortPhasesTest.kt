package app.gameport.core.ports

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PortPhasesTest {
    @Test
    fun `a download is one step, however often it tells how far it has got`() = runBlocking {
        val told = flow {
            emit(emptyMap())
            emit(mapOf("doom" to PortInstallState.Resolving))
            repeat(500) { emit(mapOf("doom" to PortInstallState.FetchingData("Doom", 1, 1, it / 500f, 1L, false))) }
            emit(mapOf("doom" to PortInstallState.PlacingData))
            emit(emptyMap())
        }.phases().toList()
        assertEquals(listOf(null, PortPhase.RESOLVING, PortPhase.FETCHING, PortPhase.PLACING, null), told.map { it["doom"] })
    }

    @Test
    fun `the steps of each port are told apart`() = runBlocking {
        val told = flow {
            repeat(3) { emit(mapOf("doom" to PortInstallState.Downloading(it / 3f, 1L), "quake" to if (it < 2) PortInstallState.Checking else PortInstallState.Installing())) }
        }.phases().toList()
        assertEquals(2, told.size)
    }
}
