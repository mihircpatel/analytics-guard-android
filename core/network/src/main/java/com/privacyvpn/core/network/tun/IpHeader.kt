package com.privacyvpn.core.network.tun

import java.net.InetAddress

data class IpHeader(
    val version: Int,
    val ihl: Int,
    val totalLength: Int,
    val protocol: Int,
    val sourceAddress: InetAddress?,
    val destinationAddress: InetAddress?,
    val sourcePort: Int?,
    val destinationPort: Int?,
    val rawHeader: ByteArray,
    val payload: ByteArray
) {
    val isTcp: Boolean get() = protocol == PROTOCOL_TCP
    val isUdp: Boolean get() = protocol == PROTOCOL_UDP

    companion object {
        const val PROTOCOL_TCP = 6
        const val PROTOCOL_UDP = 17
        const val PROTOCOL_ICMP = 1

        @Throws(IllegalArgumentException::class)
        fun parse(packet: ByteArray): IpHeader {
            if (packet.size < 20) {
                throw IllegalArgumentException("Packet too short for IP header: ${packet.size} bytes")
            }

            val versionAndIhl = packet[0].toInt() and 0xFF
            val version = versionAndIhl shr 4
            val ihl = versionAndIhl and 0x0F

            if (version != 4) {
                throw IllegalArgumentException("Unsupported IP version: $version")
            }

            val headerLength = ihl * 4
            if (packet.size < headerLength) {
                throw IllegalArgumentException("Packet truncated: header $headerLength bytes, packet ${packet.size}")
            }

            val totalLength = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
            val protocol = packet[9].toInt() and 0xFF

            val srcAddr = InetAddress.getByAddress(packet.copyOfRange(12, 16))
            val dstAddr = InetAddress.getByAddress(packet.copyOfRange(16, 20))

            val endOfPacket = if (totalLength <= packet.size) totalLength else packet.size

            var sourcePort: Int? = null
            var destinationPort: Int? = null

            if (endOfPacket >= headerLength + 4) {
                if (protocol == PROTOCOL_TCP || protocol == PROTOCOL_UDP) {
                    sourcePort = ((packet[headerLength].toInt() and 0xFF) shl 8) or
                            (packet[headerLength + 1].toInt() and 0xFF)
                    destinationPort = ((packet[headerLength + 2].toInt() and 0xFF) shl 8) or
                            (packet[headerLength + 3].toInt() and 0xFF)
                }
            }

            val headerBytes = packet.copyOfRange(0, headerLength)
            val payloadBytes = packet.copyOfRange(headerLength, endOfPacket)

            return IpHeader(
                version = version,
                ihl = ihl,
                totalLength = totalLength,
                protocol = protocol,
                sourceAddress = srcAddr,
                destinationAddress = dstAddr,
                sourcePort = sourcePort,
                destinationPort = destinationPort,
                rawHeader = headerBytes,
                payload = payloadBytes
            )
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IpHeader) return false
        return rawHeader.contentEquals(other.rawHeader) &&
                payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = rawHeader.contentHashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}
