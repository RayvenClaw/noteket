package at.linuxio.noteket

import android.graphics.Bitmap

/**
 * Robolectric takes this one in place of [App], because of its name. Its native library must be loaded by the main
 * thread; if a background thread of the app is first, the whole test process dies now and then.
 */
class TestApp : App() {
    override fun onCreate() {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        super.onCreate()
    }
}
