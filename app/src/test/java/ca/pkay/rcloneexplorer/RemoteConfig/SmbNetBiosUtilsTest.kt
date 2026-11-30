package ca.pkay.rcloneexplorer.RemoteConfig

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class SmbNetBiosUtilsTest {

    @Test
    fun computeScanHosts_excludesNetworkBroadcastAndSelf() {
        val localIp = byteArrayOf(192.toByte(), 168.toByte(), 1, 42)
        val hosts = SmbNetBiosUtils.computeScanHosts(localIp, 24)
        assertEquals(253, hosts.size)
        assertTrue(hosts.contains("192.168.1.1"))
        assertTrue(hosts.contains("192.168.1.254"))
        assertFalse(hosts.contains("192.168.1.0"))
        assertFalse(hosts.contains("192.168.1.255"))
        assertFalse(hosts.contains("192.168.1.42"))
    }

    @Test
    fun computeScanHosts_clampsLargeSubnetsTo24AndHandlesSmallSubnets() {
        val ip16 = byteArrayOf(10, 20, 5, 10)
        val clampedHosts = SmbNetBiosUtils.computeScanHosts(ip16, 16)
        assertEquals(253, clampedHosts.size)
        assertTrue(clampedHosts.contains("10.20.5.1"))
        assertFalse(clampedHosts.contains("10.20.6.1"))

        val ip30 = byteArrayOf(192.toByte(), 168.toByte(), 1, 5)
        val hosts30 = SmbNetBiosUtils.computeScanHosts(ip30, 30)
        assertEquals(listOf("192.168.1.6"), hosts30)

        assertTrue(SmbNetBiosUtils.computeScanHosts(byteArrayOf(127, 0, 0, 1), 32).isEmpty())
        assertTrue(SmbNetBiosUtils.computeScanHosts(byteArrayOf(1, 2), 24).isEmpty())
    }

    @Test
    fun buildNbstatQuery_createsValid50BytePacket() {
        val packet = SmbNetBiosUtils.buildNbstatQuery(0x1337)
        assertEquals(50, packet.size)
        assertEquals(0x13.toByte(), packet[0])
        assertEquals(0x37.toByte(), packet[1])
        assertEquals(0x01.toByte(), packet[5])
        assertEquals(0x20.toByte(), packet[12])
        assertEquals('C'.code.toByte(), packet[13])
        assertEquals('K'.code.toByte(), packet[14])
        assertEquals(0x00.toByte(), packet[45])
        assertEquals(0x00.toByte(), packet[46])
        assertEquals(0x21.toByte(), packet[47])
        assertEquals(0x00.toByte(), packet[48])
        assertEquals(0x01.toByte(), packet[49])
    }

    @Test
    fun parseNbstatResponse_extractsHostNameAndWorkgroup() {
        val out = ByteArrayOutputStream()
        // Header: txid=0x1337, flags=0x8400, qd=0, an=1, ns=0, ar=0
        out.write(byteArrayOf(0x13, 0x37, 0x84.toByte(), 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00))
        // Answer RR Name: empty root 0x00
        out.write(byteArrayOf(0x00))
        // Type=0x0021, Class=0x0001, TTL=0, RDLENGTH = 1 + 3*18 = 55
        out.write(byteArrayOf(0x00, 0x21, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 55))
        // Num names = 3
        out.write(3)
        // Entry 1: WORKSTATION <00> unique
        out.write("MYNAS          ".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x00, 0x04, 0x00))
        // Entry 2: WORKGROUP <00> group (0x8000)
        out.write("HOMEGROUP      ".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x00, 0x84.toByte(), 0x00))
        // Entry 3: FILE SERVER <20> unique
        out.write("MYNAS-SMB      ".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0x20, 0x04, 0x00))

        val bytes = out.toByteArray()
        val parsed = SmbNetBiosUtils.parseNbstatResponse(bytes, bytes.size)
        assertNotNull(parsed)
        assertEquals("MYNAS-SMB", parsed!!.hostName)
        assertEquals("HOMEGROUP", parsed.workgroup)
    }

    @Test
    fun parseNbstatResponse_handlesTruncatedOrMalformedPacketsSafely() {
        assertNull(SmbNetBiosUtils.parseNbstatResponse(ByteArray(0), 0))
        assertNull(SmbNetBiosUtils.parseNbstatResponse(ByteArray(12), 12))
        val badPointer = byteArrayOf(
            0x00, 0x01, 0x80.toByte(), 0x00,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00,
            0xC0.toByte() // truncated compression pointer
        )
        assertNull(SmbNetBiosUtils.parseNbstatResponse(badPointer, badPointer.size))
    }
}
