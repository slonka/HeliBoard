package helium314.keyboard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SttUtils
import helium314.keyboard.latin.utils.protectedPrefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * The imported library only loads when the stored checksum matches, and it is deleted when it does not.
 * A device that has not been unlocked yet cannot read that checksum at all, and in that case the file has to
 * survive so a later retry can still load it. Every one of those outcomes has to say what happened in the log,
 * because that log is what a crash report or the export carries out of the device.
 * [SttUtils] and [Log] are process wide singletons that Robolectric does not reset between methods, so all of
 * this stays in one test, and each phase is bracketed by a marker instead of an index into the log, because
 * the in-memory log drops its oldest entries once it grows too long.
 */
@RunWith(RobolectricTestRunner::class)
class SttLibraryLoadTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun libraryLoadReportsWhyItFailedAndOnlyDeletesOnARealMismatch() {
        val filesDir = SttUtils.getModelDir()?.parentFile
        assertNotNull("the stt files dir has to be reachable for this test", filesDir)
        val libFile = File(filesDir, SttUtils.STT_LIB_FILE_NAME)
        libFile.delete()

        mark("no file")
        SttUtils.loadSttLibrary()
        assertFalse(SttUtils.sHaveSttLib)
        assertTrue(logSince("no file").any { it.contains("is not in") })

        libFile.writeText("not a library")
        mark("no checksum")
        SttUtils.loadSttLibrary()
        assertTrue(logSince("no checksum").any { it.contains("no checksum was stored") })
        assertTrue("a library that cannot be verified yet must survive", libFile.exists())

        context.protectedPrefs().edit().putString(Settings.PREF_STT_LIBRARY_CHECKSUM, "a-wrong-checksum").commit()
        mark("wrong checksum")
        SttUtils.loadSttLibrary()
        assertTrue(logSince("wrong checksum").any { it.contains("does not match") })
        assertFalse("a library whose checksum does not match is dropped", libFile.exists())

        mark("after deletion")
        SttUtils.loadSttLibrary()
        assertTrue(logSince("after deletion").any { it.contains("is not in") })
        assertFalse("the deletion is not repeated", logSince("after deletion").any { it.contains("does not match") })

        libFile.writeText("not a library either")
        val realChecksum = ChecksumCalculator.checksum(libFile)
        assertTrue("the test needs a checksum for the file it just wrote", !realChecksum.isNullOrEmpty())
        context.protectedPrefs().edit().putString(Settings.PREF_STT_LIBRARY_CHECKSUM, realChecksum).commit()
        mark("matching checksum")
        SttUtils.loadSttLibrary()
        assertFalse(SttUtils.sHaveSttLib)
        assertTrue(logSince("matching checksum").any { it.contains("Could not load STT library") })
        assertTrue("a library that fails to load is not dropped", libFile.exists())

        libFile.delete()
    }

    private fun mark(phase: String) = Log.i(MARKER_TAG, "phase $phase")

    private fun logSince(phase: String): List<String> {
        val all = Log.getLog().map { it.toString() }
        val index = all.indexOfLast { it.contains("phase $phase") }
        return if (index < 0) emptyList() else all.drop(index)
    }

    companion object {
        private const val MARKER_TAG = "SttLibraryLoadTest"
    }
}
