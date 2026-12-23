package com.dandatools.engine

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Ext4Info(val sizeBytes: Long, val hasSharedBlocks: Boolean) {
    companion object {
        fun read(image: File): Ext4Info {
            val sb = BlockSource.open(image).use { ByteBuffer.wrap(it.bytes(1024, 1024)).order(ByteOrder.LITTLE_ENDIAN) }
            if (sb.getShort(0x38).toInt() and 0xFFFF != 0xEF53) error("Not an ext4 image")
            val high = if (sb.getInt(0x60) and 0x80 != 0) (sb.getInt(0x150).toLong() and 0xFFFFFFFFL) shl 32 else 0L
            val blocks = (sb.getInt(4).toLong() and 0xFFFFFFFFL) or high
            return Ext4Info(blocks * (1024L shl sb.getInt(0x18)), sb.getInt(0x64) and 0x4000 != 0)
        }
    }
}
