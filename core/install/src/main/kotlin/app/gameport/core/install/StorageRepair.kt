package app.gameport.core.install

/** What the storage access given late puts right (see [GameInstallRepository.repairAfterStorageAccess]). */
internal object StorageRepair {
    /**
     * Whether an install that failed for want of its expansion files is tried again by itself: once for each game, so a failure of another cause is not repeated at
     * every start. [writable] is a real write in the game's folder: nothing is used up while it cannot be written.
     */
    fun retries(failed: Boolean, alreadyRetried: Boolean, installed: Boolean, busy: Boolean, writable: () -> Boolean): Boolean =
        failed && !alreadyRetried && installed && !busy && writable()
}
