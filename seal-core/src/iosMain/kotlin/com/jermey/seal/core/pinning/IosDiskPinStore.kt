@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.jermey.seal.core.pinning

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/**
 * Keeps pins in a file on iOS.
 *
 * @param directoryPath A directory of your app's own. It is created if needed.
 */
public class IosDiskPinStore(private val directoryPath: String) : PinStore {
    private val filePath = "$directoryPath/seal-pins"

    override suspend fun read(): ByteArray? = NSData.dataWithContentsOfFile(filePath)?.toByteArray()

    override suspend fun write(bytes: ByteArray) {
        NSFileManager.defaultManager.createDirectoryAtPath(
            path = directoryPath,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        check(bytes.toNSData().writeToFile(filePath, atomically = true)) { "Could not save pins to $filePath" }
    }

    public companion object {
        /** Keeps pins in the app's Application Support directory, which iOS doesn't clear on its own. */
        public fun createDefault(): IosDiskPinStore {
            val directory = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first()
            return IosDiskPinStore("$directory/seal")
        }
    }
}

internal fun NSData.toByteArray(): ByteArray {
    val result = ByteArray(length.toInt())
    if (result.isNotEmpty()) result.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return result
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
