package com.bergod27.day

import android.content.Context
import java.io.DataInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream

/**
 * What the model learned from examples of this app. It goes behind what is already in the model's file, so a new lesson
 * comes with the app and the big download stays. tools/train/graft.py makes it, and explains how it is put together.
 */
class Lesson(private val open: () -> InputStream) {
    /** For the name of the file, and how long that is once the model knows the lesson. */
    val id: String
    val size: Long

    init { start().use { input -> id = input.bytes(8).decodeToString(); size = input.readLong() } }

    private fun start() = DataInputStream(open().buffered(BLOCK))

    /** Also over an earlier lesson, or one that was cut short: nothing before [original] changes but the header, and that goes last. */
    fun teach(model: File, original: Long) = start().use { input ->
        input.bytes(8 + 8)
        val zipped = DataInputStream(GZIPInputStream(input, BLOCK).buffered(BLOCK))
        val header = zipped.bytes(zipped.readInt())
        val place = zipped.readLong()
        check(place >= original)
        RandomAccessFile(model, "rw").use { file ->
            file.seek(place)
            val block = ByteArray(BLOCK)
            var left = zipped.readInt()
            while (left > 0) {
                val count = minOf(left, block.size)
                zipped.readFully(block, 0, count)
                file.write(block, 0, count)
                left -= count
            }
            // The numbers: the first bytes of all of them, then the second ones, and so on.
            val numbers = zipped.bytes(zipped.readInt())
            val many = numbers.size / 4
            var at = 0
            while (at < many) {
                val count = minOf(many - at, block.size / 4)
                for (i in 0 until count) for (b in 0..3) block[4 * i + b] = numbers[b * many + at + i]
                file.write(block, 0, 4 * count)
                at += count
            }
            check(file.filePointer == size)
            file.setLength(size)
            file.fd.sync()
            file.seek(0)
            file.write(header)
            file.fd.sync()
        }
    }

    private fun DataInputStream.bytes(count: Int) = ByteArray(count).also(::readFully)

    companion object {
        private const val BLOCK = 1 shl 16

        /** The one in this app. Without it the model works as Google made it. */
        fun of(context: Context): Lesson? = try { Lesson { context.assets.open("tutor-lesson.bin") } } catch (_: FileNotFoundException) { null }
    }
}
