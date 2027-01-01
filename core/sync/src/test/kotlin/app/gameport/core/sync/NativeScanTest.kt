package app.gameport.core.sync

import java.io.File
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** The Rust form and the Kotlin form answer the same. Skipped unless the library was built for this computer: `cargo build --release` in `native/reportscan`. */
class NativeScanTest {
    private val library = listOf("so", "dylib").map { File("native/reportscan/target/release/libgameport_reportscan.$it").absoluteFile }.firstOrNull { it.isFile }

    @Before fun load() {
        assumeTrue(library != null)
        System.load(library!!.path)
    }

    @After fun reset() {
        NativeScan.forced = null
    }

    private fun both(bytes: ByteArray): Pair<List<Any>, List<Any>> {
        fun run(native: Boolean): List<Any> {
            NativeScan.forced = native
            val found = StaticScan.Found().also { StaticScan.scan("a.so", bytes.inputStream(), it) }
            val strings = linkedSetOf<String>().also { XrStrings.scan(bytes.inputStream(), it) }
            return listOf(found.byMarker.mapValues { it.value.toList() }, found.obbPaths.toList(), strings.toList())
        }
        return run(false) to run(true)
    }

    @Test fun theSelfTestPasses() = assertTrue(NativeScan.selfTest())

    @Test fun bothFormsAnswerTheSameOnMadeUpFiles() {
        val pieces = StaticScan.MARKERS + listOf(
            "/interaction_profiles/oculus/touch_controller", "/user/hand/left/input/a/click", "OculusTouch_Left_X_Click", "/sdcard/Android/obb/com.example.game/main.obb", "a".repeat(5000),
        )
        repeat(20) { seed ->
            val random = Random(seed)
            val out = java.io.ByteArrayOutputStream()
            while (out.size() < 2_300_000) {
                when (random.nextInt(4)) {
                    0 -> out.write(pieces.random(random).toByteArray())
                    1 -> out.write(random.nextBytes(random.nextInt(1, 40_000)))
                    2 -> out.write(0)
                    else -> repeat(random.nextInt(1, 200)) { out.write(random.nextInt(0x20, 0x7f)) }
                }
            }
            val (kotlin, native) = both(out.toByteArray())
            assertEquals("seed $seed", kotlin, native)
        }
    }

    /** Real native libraries of the project, as found in a game. */
    @Test fun bothFormsAnswerTheSameOnRealLibraries() {
        val files = File("../patch/src/main/assets").walk().filter { it.extension == "so" }.toList()
        assertTrue(files.isNotEmpty())
        files.forEach { file ->
            val (kotlin, native) = both(file.readBytes())
            assertEquals(file.name, kotlin, native)
        }
    }
}
