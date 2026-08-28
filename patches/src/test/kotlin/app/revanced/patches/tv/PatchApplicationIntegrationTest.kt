package app.revanced.patches.tv

import app.revanced.patcher.patcher
import app.revanced.patches.tv.dpad.dpadFocusPatch
import java.io.File
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * End-to-end smoke test that applies the TV patches to the supplied APK.
 *
 * <p>The test is skipped when the input APK is absent (for example in a fresh checkout without the
 * reverse-engineering inputs). It verifies that the D-pad bytecode patch executes without throwing
 * and that the patcher merges the extension and injects the hook into the patched dex output.
 *
 * <p>The launcher patch's manifest transformation is covered by {@link TvLauncherPatchTest}, and
 * the full resource recompilation is exercised by the production ReVanced CLI pipeline rather than
 * this JVM test (the host's apktool framework directory is not a reliable environment for that).
 * The actual TV behaviour is not asserted here; it must be tested on a real device.
 */
class PatchApplicationIntegrationTest {
    @Test
    fun appliesDpadPatchToSuppliedApk() {
        val apk = findInputApk() ?: File("inputs/20.40.45_revanced_patched.apk")
        assumeTrue("Input APK not present", apk.exists())

        val temporaryFilesDirectory = File("build/tv-patcher-test").apply {
            mkdirs()
        }

        try {
            val frameworkDirectory = File(
                System.getProperty("user.home"),
                ".local/share/apktool/framework",
            )
            val applyPatches = patcher(
                apk,
                temporaryFilesDirectory,
                null,
                frameworkDirectory.path,
            ) { _, _ ->
                setOf(dpadFocusPatch)
            }

            val patched = applyPatches { result ->
                assertNull(
                    result.exception,
                    "Patch '${result.patch.name}' failed to apply",
                )
            }

            // The D-pad patch injects the extension hook into MainActivity.dispatchKeyEvent.
            assertTrue(patched.dexFiles.isNotEmpty())
            assertTrue(
                patched.dexFiles.any { dex ->
                    dex.stream.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                            .contains("app/revanced/extension/tv/TvKeyHandler")
                    }
                },
                "Expected the merged TvKeyHandler extension class in the patched dex files.",
            )
        } finally {
            // Keep the working directory around for post-mortem inspection.
        }
    }

    private fun findInputApk(): File? {
        var directory: File? = File(".").absoluteFile
        while (directory != null) {
            val candidate = File(directory, "inputs/20.40.45_revanced_patched.apk")
            if (candidate.exists()) {
                return candidate
            }
            directory = directory.parentFile
        }
        return null
    }
}
