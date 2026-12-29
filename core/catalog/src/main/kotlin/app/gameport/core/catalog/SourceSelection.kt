package app.gameport.core.catalog

/**
 * What the player picks among the sources of a port (the games of a series, a file or a folder of their own), and what that comes to once
 * the rules of the manifest are applied.
 *
 * - A source marked required is always taken.
 * - A source that requires another takes it along.
 * - When the manifest says "one of these" ([DataSpec.anyOf]), at least one of them must be taken.
 */
data class SourceSelection(
    /** Ids of the sources that will be taken, with what they require. */
    val taken: Set<String>,
    /** Ids taken only because another needs them, or because they are required: the player cannot untick them. */
    val forced: Set<String>,
    /** True when the choice is enough to go on. */
    val complete: Boolean,
)

object SourceSelections {
    fun resolve(data: DataSpec, chosen: Set<String>): SourceSelection {
        val byId = data.sources.associateBy { it.id }
        val required = data.sources.filter { it.required }.map { it.id }.toSet()
        val taken = (chosen.filter { it in byId }.toSet() + required).toMutableSet()
        // Dependencies, however deep: a source that requires one that requires another takes both.
        var grew = true
        while (grew) {
            grew = false
            for (id in taken.toList()) for (needed in byId[id]?.requires.orEmpty()) if (needed in byId && taken.add(needed)) grew = true
        }
        // Not to be unticked: what is required, and what another source that is taken needs.
        val forced = taken.filter { id -> id in required || taken.any { other -> other != id && id in byId[other]?.requires.orEmpty() } }.toSet()
        val anyOk = data.anyOf.isEmpty() || data.anyOf.any { it in taken }
        return SourceSelection(taken, forced, complete = anyOk && taken.isNotEmpty())
    }
}
