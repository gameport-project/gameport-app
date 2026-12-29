package app.gameport.core.sync

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.gameport.core.install.GameEventLog
import app.gameport.core.install.InstalledGames
import app.gameport.core.install.UpdateGate
import app.gameport.core.model.SavesProof
import app.gameport.core.model.SteamConnection
import app.gameport.core.steam.SteamAuthRepository
import app.gameport.core.steam.session.SteamSession
import app.gameport.core.steam.session.SteamSessionHolder
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The real [CloudSyncCoordinator] and [SaveCatchUp], on real records in a temporary folder: that each path hands the rules what they need. Steam and the game are not there. */
class SavesWiringTest {
    @get:Rule val temp = TemporaryFolder()

    private lateinit var installed: InstalledGames
    private lateinit var statuses: SyncStatusStore
    private lateinit var pending: PendingSyncStore
    private lateinit var baselines: BaselineStore
    private lateinit var coordinator: CloudSyncCoordinator
    private lateinit var catchUp: SaveCatchUp

    @Before
    fun setUp() {
        val context = FakeContext(temp.root)
        // Steam cannot be reached, though the connection was there when it was looked at: a look goes as far as asking for a session.
        val auth = answering(SteamAuthRepository::class.java, mapOf("getOffline" to MutableStateFlow(true), "getConnection" to MutableStateFlow(SteamConnection.ONLINE)))
        installed = InstalledGames(context)
        installed.put(APP, NEW)
        statuses = SyncStatusStore(context)
        pending = PendingSyncStore(context)
        baselines = BaselineStore(context)
        coordinator = CloudSyncCoordinator(
            context, SteamSessionHolder(), auth, unused(), installed, baselines, statuses, SaveSnapshotStore(context), pending, UpdateGate(), PlayDecisions(),
            GameEventLog(context), unused(), SaveSpaceStore(context), PcSaveBackups(context), unused(), unused(),
        )
        catchUp = SaveCatchUp(context, auth, statuses, installed, unused(), coordinator)
        catchUp.clock = { 0L }
    }

    @Test
    fun `an old copy is looked at when GamePort asks, and writes nothing of the game`() = runBlocking {
        coordinator.requestCatchUp(OLD, APP)
        assertEquals(BeginResult.Offline, coordinator.begin(OLD, launch = false))
        assertEquals(SavesProof.OFFLINE, coordinator.proofOf(OLD))
        assertNull(statuses.statuses.value[APP])
    }

    @Test
    fun `an old copy is not looked at when it is played, nor once GamePort is done`() = runBlocking {
        coordinator.requestCatchUp(OLD, APP)
        assertEquals(BeginResult.Unsupported, coordinator.begin(OLD, launch = true))
        coordinator.finishCatchUp(OLD)
        assertEquals(BeginResult.Unsupported, coordinator.begin(OLD, launch = false))
        // Asked about long ago: the request no longer holds.
        coordinator.requestCatchUp(OLD, APP)
        coordinator.privateMap<Long>("catchUps")[OLD] = 0L
        assertEquals(BeginResult.Unsupported, coordinator.begin(OLD, launch = false))
    }

    @Test
    fun `a removal asks for a whole look`() = runBlocking {
        val asked = mutableListOf<Pair<String, Boolean>>()
        catchUp.hook = CatchUpHook { packageName, look -> asked += packageName to look; CatchUpHook.Answer(done = true, open = false) }
        assertEquals(SavesProof.NOT_LOOKED, catchUp.prove(APP, OLD))
        assertEquals(listOf(OLD to true), asked)
    }

    @Test
    fun `a removal is told what the look came to`() = runBlocking {
        catchUp.hook = CatchUpHook { packageName, _ -> runBlocking { coordinator.begin(packageName, launch = false) }; CatchUpHook.Answer(done = true, open = false) }
        assertEquals(SavesProof.OFFLINE, catchUp.prove(APP, OLD))
    }

    @Test
    fun `chosen, then played on - the choice waits for the start that brings Steam's saves in`() {
        baselines.save(0, APP, Baseline(1, mapOf("a" to "old")))
        pending.set(APP, Side.CLOUD)
        looking(asked = false)
        // Not brought in while the game is played, and nothing is sent over what was chosen.
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Download)
        assertEquals(Side.CLOUD, pending.peek(APP))
        looking(asked = false, launch = true)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Download)
    }

    @Test
    fun `asked before a removal, the choice stays, nothing is sent and the player is asked`() {
        baselines.save(0, APP, Baseline(1, mapOf("a" to "old")))
        pending.set(APP, Side.CLOUD)
        looking(asked = true)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Download)
        assertEquals(Side.CLOUD, pending.peek(APP))
        assertEquals(SavesProof.NOT_HELD, coordinator.proofOf(NEW))
        // Even when both sides are the same.
        looking(asked = true)
        coordinator.plan(NEW, listOf(LocalFile("a", "old", 1, 1)))
        assertEquals(SavesProof.NOT_HELD, coordinator.proofOf(NEW))
    }

    /** GamePort is stopped: what it held in memory is gone, and another one starts on the same files. */
    private fun stopped() {
        coordinator.privateMap<Any>("active").clear()
        assertFalse(coordinator.isLooking(NEW))
    }

    private val status get() = statuses.statuses.value[APP]

    @Test
    fun `stopped before the comparison, the game is caught up`() {
        looking(asked = false)
        stopped()
        assertEquals(SyncStatus.PENDING, status)
        assertEquals(listOf(NEW), gamesToCatchUp(statuses.statuses.value, installed.all()) { false })
    }

    @Test
    fun `stopped before Steam took the saves, the game is caught up`() {
        baselines.save(0, APP, Baseline(1, mapOf("a" to "old")))
        looking(asked = false)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Upload)
        stopped()
        coordinator.end(NEW)
        assertEquals(SyncStatus.PENDING, status)
    }

    @Test
    fun `caught up later, a save that is newer on Steam is not replaced`() {
        baselines.save(0, APP, Baseline(1, mapOf("a" to "old")))
        looking(asked = false)
        coordinator.plan(NEW, played)
        stopped()
        // Another device played meanwhile.
        looking(asked = false, steam = "newer")
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Conflict)
        coordinator.end(NEW)
        assertEquals("the player is asked at the next start, and nothing is tried before", SyncStatus.WAITING, status)
        looking(asked = false, steam = "newer", launch = true)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Conflict)
        assertEquals(NEW, coordinator.conflicts.value.keys.single())
    }

    @Test
    fun `caught up once Steam took the saves but GamePort was stopped before it knew, nothing is sent again`() {
        baselines.save(0, APP, Baseline(1, mapOf("a" to "old")))
        looking(asked = false)
        coordinator.plan(NEW, played)
        stopped()
        looking(asked = false, steam = "new")
        assertEquals(SyncAction.None, coordinator.plan(NEW, played))
        assertEquals(SyncStatus.OK, status)
        assertEquals(mapOf("a" to "new"), baselines.load(0, APP)?.files)
    }

    @Test
    fun `a download is only done once the game says it is`() {
        baselines.save(0, APP, Baseline(1, mapOf("a" to "new")))
        looking(asked = false, launch = true)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Download)
        assertEquals(SyncStatus.PENDING, status)
        coordinator.acknowledgeDownload(NEW, listOf(LocalFile("a", "old", 1, 1)))
        assertEquals(SyncStatus.OK, status)
    }

    @Test
    fun `the saves chosen on Steam wait for the start, whatever GamePort looks at by itself`() {
        baselines.save(0, APP, Baseline(1, mapOf("a" to "old")))
        pending.set(APP, Side.CLOUD)
        looking(asked = false)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Download)
        assertEquals(Side.CLOUD, pending.peek(APP))
        assertEquals(SyncStatus.WAITING, status)
    }

    @Test
    fun `Steam's saves chosen, a download cut - the next look brings them again and sends nothing`() {
        // Only the device changed since both sides agreed.
        baselines.save(0, APP, Baseline(1, mapOf("a" to "old")))
        pending.set(APP, Side.CLOUD)
        looking(asked = false, launch = true)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Download)
        stopped()
        looking(asked = false, launch = true)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Download)
        assertEquals(Side.CLOUD, pending.peek(APP))
        coordinator.acknowledgeDownload(NEW, listOf(LocalFile("a", "old", 1, 1)))
        assertNull(pending.peek(APP))
    }

    @Test
    fun `this device's saves chosen, a sending cut - they are sent again and nothing is brought down`() {
        // Only Steam changed since both sides agreed.
        baselines.save(0, APP, Baseline(1, mapOf("a" to "new")))
        pending.set(APP, Side.LOCAL)
        looking(asked = false, steam = "newer", launch = true)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Upload)
        stopped()
        looking(asked = false, steam = "newer", launch = true)
        assertTrue(coordinator.plan(NEW, played) is SyncAction.Upload)
        assertEquals(Side.LOCAL, pending.peek(APP))
        // Steam took them, though GamePort was stopped before it knew.
        looking(asked = false, steam = "new")
        assertEquals(SyncAction.None, coordinator.plan(NEW, played))
        assertNull(pending.peek(APP))
    }

    @Test
    fun `sending this device's saves, when it has none left, removes nothing from Steam`() {
        baselines.save(0, APP, Baseline(1, mapOf("a" to "old")))
        pending.set(APP, Side.LOCAL)
        looking(asked = false, launch = true)
        assertTrue(coordinator.plan(NEW, emptyList()) is SyncAction.Download)
        assertNull(pending.peek(APP))
    }

    @Test
    fun `a look that had nothing to compare does not stay open`() {
        looking(asked = false)
        coordinator.end(NEW)
        assertEquals(SyncStatus.OK, status)
        coordinator.observeLocal(NEW, played)
        looking(asked = false)
        coordinator.end(NEW)
        assertEquals(SyncStatus.PENDING, status)
    }

    @Test
    fun `what an earlier version left behind is caught up after the update, once`() {
        val snapshots: SaveSnapshotStore = coordinator.field("snapshots")
        snapshots.saveCloud(APP, listOf(SnapFile("a", 1, 1, "old")))
        snapshots.saveLocal(APP, listOf(SnapFile("a", 1, 2, "new")))
        snapshots.saveCloud(OTHER, listOf(SnapFile("a", 1, 1, "same")))
        snapshots.saveLocal(OTHER, listOf(SnapFile("a", 1, 1, "same")))
        statuses.record(APP, SyncStatus.OK)
        statuses.record(OTHER, SyncStatus.OK)
        coordinator.lookOverSyncs()
        assertEquals(mapOf(APP to SyncStatus.PENDING, OTHER to SyncStatus.OK), statuses.statuses.value)
        statuses.record(APP, SyncStatus.OK)
        coordinator.lookOverSyncs()
        assertEquals(SyncStatus.OK, status)
    }

    @Test
    fun `GamePort sends what waits when it starts, without the game being played`() = runBlocking {
        val asked = java.util.concurrent.LinkedBlockingQueue<String>()
        catchUp.onScreen = { false }
        catchUp.hook = CatchUpHook { packageName, _ -> asked += packageName; CatchUpHook.Answer(done = true, open = false) }
        looking(asked = false)
        stopped()
        catchUp.start()
        assertEquals(NEW, asked.poll(5, java.util.concurrent.TimeUnit.SECONDS))
    }

    private val played = listOf(LocalFile("a", "new", 1, 2))

    /** The state [CloudSyncCoordinator.begin] leaves once Steam listed its saves, here one file, older than what was played. */
    private fun looking(asked: Boolean, steam: String = "old", launch: Boolean = false, last: Boolean = true) {
        val records = GameRecords(APP, statuses, coordinator.field("snapshots"), baselines, pending)
        val type = Class.forName("app.gameport.core.sync.CloudSyncCoordinator\$Active")
        val constructor = type.declaredConstructors.first { it.parameterTypes.none { p -> p.simpleName == "DefaultConstructorMarker" } }.apply { isAccessible = true }
        val cloud = mapOf("a" to CloudFile("a", "a", steam, 1, 1))
        coordinator.privateMap<Any>("active")[NEW] = constructor.newInstance(NEW, APP, "A game", unused<SteamSession>(), CloudPaths(emptyList(), 0, 0), cloud, 1L, SavePass.ANDROID, 0, asked, records, launch, last)
        // What begin says once Steam listed its saves.
        records.cloud(SavePass.ANDROID, cloud.values.map { SnapFile(it.rel, it.size, it.timestamp, it.sha1) })
        records.status(SyncStatus.PENDING)
    }

    private fun <T> Any.field(name: String): T {
        @Suppress("UNCHECKED_CAST")
        return javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this) as T
    }

    private fun <V> CloudSyncCoordinator.privateMap(name: String): ConcurrentHashMap<String, V> = field(name)

    private companion object {
        const val APP = 10
        const val OTHER = 11
        const val OLD = "a.b"
        const val NEW = "com.gameport.g10"

        /** An object the tested paths never use: made without its constructor, which wants Android. */
        inline fun <reified T> unused(): T {
            if (T::class.java.isInterface) return answering(T::class.java, emptyMap())
            val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            return unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, T::class.java) as T
        }

        fun <T> answering(type: Class<T>, answers: Map<String, Any>): T =
            type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ -> answers[method.name] ?: if (method.name == "restoreSession") Unit else error("not expected: ${method.name}") })!!
    }

    internal class FakeContext(private val root: File) : ContextWrapper(null) {
        private val prefs = HashMap<String, SharedPreferences>()
        override fun getFilesDir(): File = root
        override fun getCacheDir(): File = root
        override fun getApplicationContext(): Context = this
        override fun getApplicationInfo() = android.content.pm.ApplicationInfo()
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs.getOrPut(name) { FakePreferences() }
    }

    private class FakePreferences : SharedPreferences, SharedPreferences.Editor {
        private val values = HashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = HashMap(values)
        override fun getString(key: String, default: String?) = values[key] as String? ?: default
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, default: MutableSet<String>?) = values[key] as MutableSet<String>? ?: default
        override fun getInt(key: String, default: Int) = values[key] as Int? ?: default
        override fun getLong(key: String, default: Long) = values[key] as Long? ?: default
        override fun getFloat(key: String, default: Float) = values[key] as Float? ?: default
        override fun getBoolean(key: String, default: Boolean) = values[key] as Boolean? ?: default
        override fun contains(key: String) = key in values
        override fun edit(): SharedPreferences.Editor = this
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        private fun put(key: String, value: Any?) = apply { values[key] = value }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: MutableSet<String>?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = apply { values.remove(key) }
        override fun clear() = apply { values.clear() }
        override fun commit() = true
        override fun apply() = Unit
    }
}
