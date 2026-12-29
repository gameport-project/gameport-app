package app.gameport.core.sync

import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BackgroundScopeTest {
    @Test
    fun `an error that was not foreseen is told and the scope goes on`() = runBlocking {
        val told = mutableListOf<Throwable>()
        val scope = backgroundScope { told += it }
        val missing = NoSuchMethodError("readNBytes")
        scope.launch { throw missing }.join()
        var ran = false
        joinAll(scope.launch { ran = true })
        assertEquals(listOf<Throwable>(missing), told)
        assertEquals(true, ran)
    }
}
