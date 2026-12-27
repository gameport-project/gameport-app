package app.gameport.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceModelsTest {
    @Test
    fun aQuestThatCallsItselfQuestIsReadFromItsCodename() {
        assertEquals("Quest 2", DeviceModels.of("Quest", "hollywood"))
        assertEquals("Quest 3", DeviceModels.of("Quest", "eureka"))
        assertEquals("Quest 3S", DeviceModels.of("Quest", "panther"))
        assertEquals("Quest Pro", DeviceModels.of("Quest", "seacliff"))
    }

    @Test
    fun theFirstQuestAndAnUnknownCodenameStayQuest() {
        assertEquals("Quest", DeviceModels.of("Quest", "monterey"))
        assertEquals("Quest", DeviceModels.of("Quest", ""))
    }

    @Test
    fun anyOtherModelIsLeftAsItIs() {
        assertEquals("Quest 3S", DeviceModels.of("Quest 3S", "eureka"))
        assertEquals("A8110", DeviceModels.of("A8110", "PICOA8110"))
    }
}
