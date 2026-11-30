package ca.pkay.rcloneexplorer.RemoteConfig

data class NetBiosIdentity(
    val hostName: String?,
    val workgroup: String?
)

object SmbNetBiosUtils {

    private const val NBSTAT_WILDCARD_QNAME = "CKAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
    private const val NBSTAT_TYPE = 0x0021
    private const val NB_CLASS_IN = 0x0001
    private const val MAX_SCAN_PREFIX = 24
    private const val GROUP_FLAG = 0x8000

    @JvmStatic
    fun computeScanHosts(localIp: ByteArray, prefixLength: Short): List<String> {
        if (localIp.size != 4) {
            return emptyList()
        }
        val clampedPrefix = prefixLength.toInt().coerceIn(0, 32)
        val effectivePrefix = maxOf(clampedPrefix, MAX_SCAN_PREFIX)
        if (effectivePrefix >= 31) {
            return emptyList()
        }

        val ipInt = ((localIp[0].toLong() and 0xFF) shl 24) or
            ((localIp[1].toLong() and 0xFF) shl 16) or
            ((localIp[2].toLong() and 0xFF) shl 8) or
            (localIp[3].toLong() and 0xFF)

        val mask = (0xFFFFFFFFL shl (32 - effectivePrefix)) and 0xFFFFFFFFL
        val network = ipInt and mask
        val broadcast = network or (mask.inv() and 0xFFFFFFFFL)

        val hosts = ArrayList<String>()
        var addr = network + 1
        while (addr < broadcast) {
            if (addr != ipInt) {
                hosts.add(formatIpv4(addr))
            }
            addr++
        }
        return hosts
    }

    private fun formatIpv4(ip: Long): String {
        val b0 = (ip ushr 24) and 0xFF
        val b1 = (ip ushr 16) and 0xFF
        val b2 = (ip ushr 8) and 0xFF
        val b3 = ip and 0xFF
        return "$b0.$b1.$b2.$b3"
    }

    @JvmStatic
    fun buildNbstatQuery(transactionId: Int = 0x1337): ByteArray {
        val packet = ByteArray(50)
        // Header (12 bytes)
        packet[0] = ((transactionId ushr 8) and 0xFF).toByte()
        packet[1] = (transactionId and 0xFF).toByte()
        packet[2] = 0x00 // Flags high (standard query)
        packet[3] = 0x00 // Flags low
        packet[4] = 0x00 // QDCOUNT high
        packet[5] = 0x01 // QDCOUNT low = 1
        // ANCOUNT, NSCOUNT, ARCOUNT are 0

        // Question QNAME: length byte (32) + 32 encoded chars + terminator (0)
        packet[12] = 0x20
        val qnameBytes = NBSTAT_WILDCARD_QNAME.toByteArray(Charsets.US_ASCII)
        System.arraycopy(qnameBytes, 0, packet, 13, 32)
        packet[45] = 0x00

        // QTYPE = 0x0021 (NBSTAT)
        packet[46] = ((NBSTAT_TYPE ushr 8) and 0xFF).toByte()
        packet[47] = (NBSTAT_TYPE and 0xFF).toByte()
        // QCLASS = 0x0001 (IN)
        packet[48] = ((NB_CLASS_IN ushr 8) and 0xFF).toByte()
        packet[49] = (NB_CLASS_IN and 0xFF).toByte()

        return packet
    }

    @JvmStatic
    fun parseNbstatResponse(packet: ByteArray, length: Int): NetBiosIdentity? {
        val safeLen = minOf(length, packet.size)
        if (safeLen < 12) {
            return null
        }

        val qdCount = readUInt16(packet, 4)
        val anCount = readUInt16(packet, 6)
        if (anCount <= 0) {
            return null
        }

        var offset = 12
        for (q in 0 until qdCount) {
            offset = skipDnsName(packet, safeLen, offset)
            if (offset < 0 || offset + 4 > safeLen) {
                return null
            }
            offset += 4
        }

        for (a in 0 until anCount) {
            offset = skipDnsName(packet, safeLen, offset)
            if (offset < 0 || offset + 10 > safeLen) {
                return null
            }
            val rrType = readUInt16(packet, offset)
            val rdLength = readUInt16(packet, offset + 8)
            offset += 10
            if (offset + rdLength > safeLen) {
                return null
            }

            if (rrType == NBSTAT_TYPE && rdLength >= 1) {
                val numNames = packet[offset].toInt() and 0xFF
                var pos = offset + 1
                var fileServerName: String? = null
                var workstationName: String? = null
                var workgroup: String? = null

                for (i in 0 until numNames) {
                    if (pos + 18 > offset + rdLength) {
                        break
                    }
                    val rawName = String(packet, pos, 15, Charsets.US_ASCII)
                    val cleanName = rawName.trim { it <= ' ' || it == '\u0000' }
                    val suffix = packet[pos + 15].toInt() and 0xFF
                    val flags = readUInt16(packet, pos + 16)
                    val isGroup = (flags and GROUP_FLAG) != 0
                    pos += 18

                    if (cleanName.isEmpty() || cleanName.contains("__MSBROWSE__")) {
                        continue
                    }

                    if (!isGroup && suffix == 0x20 && fileServerName == null) {
                        fileServerName = cleanName
                    } else if (!isGroup && suffix == 0x00 && workstationName == null) {
                        workstationName = cleanName
                    } else if (isGroup && suffix == 0x00 && workgroup == null) {
                        workgroup = cleanName
                    }
                }

                val bestHost = fileServerName ?: workstationName
                if (bestHost != null || workgroup != null) {
                    return NetBiosIdentity(bestHost, workgroup)
                }
            }

            offset += rdLength
        }

        return null
    }

    private fun readUInt16(packet: ByteArray, offset: Int): Int {
        return ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
    }

    private fun skipDnsName(packet: ByteArray, safeLen: Int, startOffset: Int): Int {
        var offset = startOffset
        var hops = 0
        while (offset < safeLen && hops < 128) {
            val len = packet[offset].toInt() and 0xFF
            if (len == 0) {
                return offset + 1
            }
            if ((len and 0xC0) == 0xC0) {
                return if (offset + 2 <= safeLen) offset + 2 else -1
            }
            offset += 1 + len
            hops++
        }
        return -1
    }
}
