package at.linuxio.noteket

import at.linuxio.noteket.data.Store
import at.linuxio.noteket.phone.awake
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shuts the app after it was left, if that is wanted. It opens with what opens the phone: finger, face, PIN or pattern; the
 * app never sees any of it. Whether it is on belongs to this phone and is no part of a backup.
 */
class Lock(private val store: Store, private val clock: () -> Long = ::awake, /** Whether the phone has a lock. */ private val secure: () -> Boolean) {
    /** Only a phone that is locked itself can open the app. */
    val possible get() = secure()

    /** Without a lock on the phone there is nothing to open it with, so nobody is shut out. */
    val on get() = store.memory.value.lock && possible

    /** Whoever only looks at a message does not have to open it again. */
    private val grace get() = store.memory.value.lockAfter * 1000L

    private val _shut = MutableStateFlow(on)
    val shut: StateFlow<Boolean> = _shut.asStateFlow()

    private var left: Long? = null
    private var errand = false

    /** The next time the app is left it is to fetch something, e.g. a photo. That may take a while. */
    fun errand() {
        errand = true
    }

    /** Nothing came of the errand, or it is over without the app having been left: the next time counts as any other. */
    fun stayed() {
        if (left == null) errand = false
    }

    fun leave() {
        left = clock()
    }

    fun come() {
        val away = left?.let { clock() - it }
        if (!on) _shut.value = false
        else if (away != null && away >= if (errand) maxOf(ERRAND, grace) else grace) _shut.value = true
        left = null
        errand = false
    }

    fun open() {
        _shut.value = false
        stayed()
    }

    fun set(on: Boolean) {
        store.memory { it.copy(lock = on) }
        open()
    }

    companion object {
        const val ERRAND = 10 * 60_000L
    }
}
