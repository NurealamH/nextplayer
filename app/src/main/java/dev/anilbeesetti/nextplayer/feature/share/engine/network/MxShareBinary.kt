package dev.anilbeesetti.nextplayer.feature.share.engine.network

internal fun ByteArray.readUInt16BigEndian(offset: Int = 0): Int {
    require(offset >= 0 && offset + 2 <= size) {
        "Index out of bounds: offset=$offset, size=$size"
    }
    val b0 = this[offset].toInt() and 0xFF
    val b1 = this[offset + 1].toInt() and 0xFF
    return (b0 shl 8) or b1
}

internal fun ByteArray.writeUInt16BigEndian(value: Int, offset: Int = 0) {
    require(offset >= 0 && offset + 2 <= size) {
        "Index out of bounds: offset=$offset, size=$size"
    }
    require(value in 0..0xFFFF) { "Value $value out of range for uint16 [0, 65535]" }
    this[offset] = ((value ushr 8) and 0xFF).toByte()
    this[offset + 1] = (value and 0xFF).toByte()
}

internal fun ByteArray.readInt32BigEndian(offset: Int = 0): Int {
    require(offset >= 0 && offset + 4 <= size) {
        "Index out of bounds: offset=$offset, size=$size"
    }
    val b0 = this[offset].toInt() and 0xFF
    val b1 = this[offset + 1].toInt() and 0xFF
    val b2 = this[offset + 2].toInt() and 0xFF
    val b3 = this[offset + 3].toInt() and 0xFF
    return (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
}

internal fun ByteArray.writeInt32BigEndian(value: Int, offset: Int = 0) {
    require(offset >= 0 && offset + 4 <= size) {
        "Index out of bounds: offset=$offset, size=$size"
    }
    this[offset] = ((value ushr 24) and 0xFF).toByte()
    this[offset + 1] = ((value ushr 16) and 0xFF).toByte()
    this[offset + 2] = ((value ushr 8) and 0xFF).toByte()
    this[offset + 3] = (value and 0xFF).toByte()
}

internal fun ByteArray.readInt64BigEndian(offset: Int = 0): Long {
    require(offset >= 0 && offset + 8 <= size) {
        "Index out of bounds: offset=$offset, size=$size"
    }
    val b0 = this[offset].toLong() and 0xFFL
    val b1 = this[offset + 1].toLong() and 0xFFL
    val b2 = this[offset + 2].toLong() and 0xFFL
    val b3 = this[offset + 3].toLong() and 0xFFL
    val b4 = this[offset + 4].toLong() and 0xFFL
    val b5 = this[offset + 5].toLong() and 0xFFL
    val b6 = this[offset + 6].toLong() and 0xFFL
    val b7 = this[offset + 7].toLong() and 0xFFL
    return (b0 shl 56) or (b1 shl 48) or (b2 shl 40) or (b3 shl 32) or
        (b4 shl 24) or (b5 shl 16) or (b6 shl 8) or b7
}

internal fun ByteArray.writeInt64BigEndian(value: Long, offset: Int = 0) {
    require(offset >= 0 && offset + 8 <= size) {
        "Index out of bounds: offset=$offset, size=$size"
    }
    for (i in 7 downTo 0) {
        this[offset + (7 - i)] = ((value ushr (i * 8)) and 0xFFL).toByte()
    }
}
