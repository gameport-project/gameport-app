package app.gameport.core.ports

import app.gameport.core.catalog.PortCatalog
import app.gameport.core.catalog.PortEntry
import app.gameport.core.catalog.forDevice
import app.gameport.core.device.DeviceProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The ports of the list this device can show. A device without VR has none as long as every port of the list needs VR: nothing of the ports is shown there then. */
@Singleton
class DevicePorts @Inject constructor(private val catalog: PortCatalog, private val device: DeviceProfile) {
    fun observe(): Flow<List<PortEntry>> = catalog.observe().map { it.forDevice(device.vrPlatform?.id, device.countedModel) }.distinctUntilChanged()

    /** Whether there is one at all. */
    fun observeAny(): Flow<Boolean> = observe().map { it.isNotEmpty() }.distinctUntilChanged()

    /** Looks for a newer list, when it is time to. */
    suspend fun refresh() = catalog.refresh()
}
