package helium314.keyboard

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.utils.GestureData
import helium314.keyboard.latin.utils.GestureDataDao
import helium314.keyboard.latin.utils.KeyboardInfo
import helium314.keyboard.latin.utils.Suggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * A db whose user_version already equals [Database]'s VERSION never runs onUpgrade again, so a table it
 * was created without stays missing and every query on it throws "no such table: GESTURE_DATA".
 * A db reaches that state when it was built from another branch, or restored from a backup made there.
 * [Database] and [GestureDataDao] are process wide singletons that Robolectric does not reset between
 * methods, so everything touching them stays in this single test.
 */
@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun missingGestureDataTableIsRepairedWhenTheDatabaseIsOpened() {
        val stale = createCurrentVersionDatabaseWithoutGestureData(Database.NAME)
        assertThrows(SQLiteException::class.java) { countGestureRows(stale) }

        val dao = GestureDataDao(Database.getInstance(context))
        assertEquals(0, dao.count(exported = false))
        assertTrue(dao.isEmpty())
        dao.add(gestureData(), "hello", 1L)
        assertEquals(1, dao.count(exported = false))

        val restored = createCurrentVersionDatabaseWithoutGestureData("${Database.NAME}_restored")
        Database.copyFromDb(restored, context)
        assertFalse(restored.exists())
        assertEquals(0, dao.count(exported = false))

        val unrepaired = createCurrentVersionDatabaseWithoutGestureData("${Database.NAME}_read_only")
        SQLiteDatabase.openDatabase(unrepaired.path, null, SQLiteDatabase.OPEN_READONLY).use { readOnly ->
            assertTrue(readOnly.isReadOnly)
            Database.getInstance(context).onOpen(readOnly)
        }
    }

    private fun createCurrentVersionDatabaseWithoutGestureData(name: String): File {
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(ClipboardDao.CREATE_TABLE)
            db.execSQL(ClipboardDao.ADD_FILE_COLUMN)
            db.execSQL(ClipboardDao.ADD_MIME_TYPE_COLUMN)
            db.version = STALE_VERSION
        }
        return file
    }

    private fun countGestureRows(file: File) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT COUNT(1) FROM GESTURE_DATA", null).use { it.moveToFirst() }
        }
    }

    private fun gestureData() = GestureData(
        application = "test",
        knownLibrary = null,
        targetWord = "hello",
        dictionaries = emptyList(),
        suggestions = listOf(Suggestion("hello", 1)),
        gesture = emptyList(),
        keyboardInfo = KeyboardInfo(1, 1, emptyList()),
        activeMode = false,
        uuid = null
    )

    companion object {
        private const val STALE_VERSION = 3
    }
}
