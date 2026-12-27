package app.gameport.core.model

/** The model of a device as the players' answers are counted by, and as the relay names devices. */
object DeviceModels {
    // Some Quests give "Quest", the model of the first one, whatever they are: the codename says which they are. The relay reads them the same way.
    private val questsCalledQuest = mapOf("hollywood" to "Quest 2", "eureka" to "Quest 3", "panther" to "Quest 3S", "seacliff" to "Quest Pro")

    fun of(model: String, codename: String): String = if (model == "Quest") questsCalledQuest[codename] ?: model else model
}
