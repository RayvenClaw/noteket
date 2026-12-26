package at.linuxio.noteket

import android.view.WindowManager
import org.robolectric.shadows.ShadowLooper
import android.app.KeyguardManager
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class LockTest {
    private val app: App = ApplicationProvider.getApplicationContext()
    private val phone = shadowOf(app.getSystemService(KeyguardManager::class.java))
    private var clock = 1_000_000L

    private fun lock(on: Boolean = true, secure: Boolean = true): Lock {
        phone.setIsDeviceSecure(secure)
        app.store.memory { it.copy(lock = on, lockAfter = 30, secure = false) }
        return Lock(app, app.store) { clock }
    }

    private fun Lock.awayFor(millis: Long) {
        leave()
        clock += millis
        come()
    }

    @Test fun `it is shut when the app starts, and after it was left for a while`() {
        val lock = lock()
        assertTrue(lock.shut.value)
        lock.open()
        lock.awayFor(5_000)
        assertFalse("only looked at a message", lock.shut.value)
        lock.awayFor(31_000)
        assertTrue(lock.shut.value)
        lock.awayFor(1_000)
        assertTrue("leaving does not open it", lock.shut.value)
    }

    @Test fun `taking a photo may take longer, but not for ever, and only once`() {
        val lock = lock().apply { open() }
        lock.errand()
        lock.awayFor(5 * 60_000)
        assertFalse(lock.shut.value)
        lock.awayFor(5 * 60_000)
        assertTrue(lock.shut.value)
        lock.open()
        lock.errand()
        lock.awayFor(11 * 60_000)
        assertTrue(lock.shut.value)
    }

    @Test fun `whoever has opened it with a finger has not left it for an errand`() {
        val lock = lock()
        // the phone's question lies over the app, which is not left for it
        lock.errand()
        lock.open()
        lock.awayFor(31_000)
        assertTrue(lock.shut.value)
        // the PIN has a page of its own: that is left and come back to
        lock.errand()
        lock.leave()
        clock += 60_000
        lock.open()
        lock.come()
        assertFalse(lock.shut.value)
        lock.awayFor(31_000)
        assertTrue(lock.shut.value)
    }

    @Test fun `it shuts as soon as was chosen`() {
        val lock = lock().apply { open() }
        app.store.memory { it.copy(lockAfter = 0) }
        lock.awayFor(0)
        assertTrue(lock.shut.value)
        lock.open()
        app.store.memory { it.copy(lockAfter = 15 * 60) }
        lock.awayFor(14 * 60_000)
        assertFalse(lock.shut.value)
        lock.errand()
        lock.awayFor(14 * 60_000)
        assertFalse("an errand is never shorter", lock.shut.value)
        lock.awayFor(15 * 60_000)
        assertTrue(lock.shut.value)
    }

    @Test fun `screenshots are possible unless somebody wants none`() {
        lock(on = false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun secure(): Boolean {
                ShadowLooper.idleMainLooper()
                var flags = 0
                scenario.onActivity { flags = it.window.attributes.flags }
                return flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            }
            assertFalse(secure())
            app.store.memory { it.copy(secure = true) }
            assertTrue(secure())
            app.store.memory { it.copy(secure = false) }
            assertFalse(secure())
        }
    }

    @Test fun `without it, and without a lock on the phone, nobody is shut out`() {
        assertFalse(lock(on = false).apply { awayFor(1_000_000) }.shut.value)
        assertFalse(lock(secure = false).shut.value)
        // the phone's own lock was taken away meanwhile
        val lock = lock()
        phone.setIsDeviceSecure(false)
        lock.awayFor(60_000)
        assertFalse(lock.shut.value)
    }

    @Test fun `nothing is seen of the app while it is behind another one`() {
        lock()
        app.lock.open()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun seen(): Int {
                var visibility = -1
                scenario.onActivity { visibility = it.findViewById<View>(android.R.id.content).visibility }
                return visibility
            }
            assertEquals(View.VISIBLE, seen())
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            assertEquals(View.INVISIBLE, seen())
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            assertEquals("left for a moment only", View.VISIBLE, seen())
        }
    }
}
