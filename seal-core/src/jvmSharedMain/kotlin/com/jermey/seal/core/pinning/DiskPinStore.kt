package com.jermey.seal.core.pinning

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Keeps pins in a file, for Android and desktop.
 *
 * @param directory A directory of your app's own, such as `context.filesDir` on Android. It is created if needed.
 */
public class DiskPinStore(private val directory: File) : PinStore {
    private val file = File(directory, "seal-pins")

    override suspend fun read(): ByteArray? = withContext(Dispatchers.IO) {
        if (file.exists()) file.readBytes() else null
    }

    override suspend fun write(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        directory.mkdirs()
        // Written beside the target and then moved, so that a crash can't leave a half-written file.
        val temporary = File.createTempFile("seal-pins", ".tmp", directory)
        try {
            temporary.writeBytes(bytes)
            if (!temporary.renameTo(file)) throw IOException("Could not save pins to $file")
        } finally {
            temporary.delete()
        }
    }
}
