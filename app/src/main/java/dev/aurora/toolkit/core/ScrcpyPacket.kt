package dev.aurora.toolkit.core

import java.io.DataInputStream

internal sealed interface ScrcpyPacket {
    data class Session(val width: Int, val height: Int) : ScrcpyPacket
    data class Frame(val length: Int, val pts: Long, val config: Boolean) : ScrcpyPacket

    companion object {
        const val MAX_FRAME_BYTES = 4 * 1024 * 1024

        fun readHeader(input: DataInputStream): ScrcpyPacket {
            val first = input.readInt()
            val second = input.readInt()
            val third = input.readInt()
            if (first < 0) {
                check(second in 1..4096 && third in 1..4096) { "Invalid scrcpy dimensions" }
                return Session(second, third)
            }
            check(third in 1..MAX_FRAME_BYTES) { "Invalid scrcpy packet length" }
            val pts = ((first.toLong() and 0x1fffffffL) shl 32) or (second.toLong() and 0xffffffffL)
            return Frame(third, pts, first and 0x40000000 != 0)
        }
    }
}
