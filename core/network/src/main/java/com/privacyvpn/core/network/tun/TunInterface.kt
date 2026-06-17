package com.privacyvpn.core.network.tun

import android.os.ParcelFileDescriptor
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

class TunInterface(private val tunFd: ParcelFileDescriptor) : AutoCloseable {

    private val inputStream: FileInputStream
    private val outputStream: FileOutputStream
    private var isClosed = false

    init {
        val fd: FileDescriptor = try {
            val dupFd = tunFd.dup()
            dupFd.fileDescriptor
        } catch (e: Exception) {
            tunFd.fileDescriptor
        }
        inputStream = FileInputStream(fd)
        outputStream = FileOutputStream(fd)
    }

    @Throws(IOException::class)
    fun read(buffer: ByteArray): Int {
        if (isClosed) return -1
        return try {
            inputStream.read(buffer)
        } catch (e: IOException) {
            if (isClosed) -1 else throw e
        }
    }

    @Throws(IOException::class)
    fun write(data: ByteArray, offset: Int = 0, length: Int = data.size) {
        if (isClosed) return
        try {
            outputStream.write(data, offset, length)
            outputStream.flush()
        } catch (e: IOException) {
            if (!isClosed) throw e
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        try {
            inputStream.close()
        } catch (_: Exception) {
        }
        try {
            outputStream.close()
        } catch (_: Exception) {
        }
        try {
            tunFd.close()
        } catch (_: Exception) {
        }
    }

    fun isActive(): Boolean = !isClosed
}
