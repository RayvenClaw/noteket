package at.linuxio.noteket.phone

/** Writes a ZIP file. Closing it writes its table of contents, and closes [out]. */
expect class Zip(out: OutputStream) : AutoCloseable {
    /** [small]: worth being compressed. */
    fun add(name: String, small: Boolean, content: (OutputStream) -> Unit)
    override fun close()
}

/** Reads a ZIP file from its beginning to its end. */
expect class Unzip(input: InputStream) : AutoCloseable {
    /** Goes to the next file, and says what it is called; null if there is none. */
    fun next(): String?
    /** The file one is at. */
    val content: InputStream
    override fun close()
}

/** What is wrong with a ZIP file, if that is what [e] says; null if it says something else. */
expect fun damage(e: IOException): String?
