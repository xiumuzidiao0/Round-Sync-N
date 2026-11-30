package ca.pkay.rcloneexplorer.RemoteConfig

import ca.pkay.rcloneexplorer.Rclone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbConfigUtilsTest {

    @Test
    fun parseSmbHostInput_handlesPlainIpAndHostname() {
        val ip = SmbConfigUtils.parseSmbHostInput("  192.168.1.50  ")
        assertEquals("192.168.1.50", ip.host)
        assertNull(ip.port)
        assertNull(ip.share)
        assertNull(ip.user)
        assertNull(ip.domain)

        val hostname = SmbConfigUtils.parseSmbHostInput("nas.local")
        assertEquals("nas.local", hostname.host)
        assertNull(hostname.port)
    }

    @Test
    fun parseSmbHostInput_handlesHostPortAndIpv6() {
        val hostPort = SmbConfigUtils.parseSmbHostInput("fileserver.lan:1445")
        assertEquals("fileserver.lan", hostPort.host)
        assertEquals(1445, hostPort.port)

        val invalidPort = SmbConfigUtils.parseSmbHostInput("fileserver.lan:99999")
        assertEquals("fileserver.lan", invalidPort.host)
        assertNull(invalidPort.port)

        val bareIpv6 = SmbConfigUtils.parseSmbHostInput("fe80::1")
        assertEquals("fe80::1", bareIpv6.host)
        assertNull(bareIpv6.port)

        val bracketIpv6 = SmbConfigUtils.parseSmbHostInput("[fe80::1]:2445/Media")
        assertEquals("fe80::1", bracketIpv6.host)
        assertEquals(2445, bracketIpv6.port)
        assertEquals("Media", bracketIpv6.share)
    }

    @Test
    fun parseSmbHostInput_handlesSchemesCredentialsAndUnc() {
        val smbUrl = SmbConfigUtils.parseSmbHostInput("smb://CORP;alice@10.0.0.5:4450/Backups$/2026")
        assertEquals("10.0.0.5", smbUrl.host)
        assertEquals(4450, smbUrl.port)
        assertEquals("CORP", smbUrl.domain)
        assertEquals("alice", smbUrl.user)
        assertEquals("Backups$", smbUrl.share)

        val cifsUrl = SmbConfigUtils.parseSmbHostInput("CIFS://bob:secret@nas.home/Public")
        assertEquals("nas.home", cifsUrl.host)
        assertEquals("bob", cifsUrl.user)
        assertEquals("Public", cifsUrl.share)

        val unc = SmbConfigUtils.parseSmbHostInput("\\\\192.168.10.20\\Movies\\4K")
        assertEquals("192.168.10.20", unc.host)
        assertNull(unc.port)
        assertEquals("Movies", unc.share)
    }

    @Test
    fun remoteNameAndPortValidation() {
        assertTrue(SmbConfigUtils.isValidRemoteName("HomeNAS"))
        assertTrue(SmbConfigUtils.isValidRemoteName("my_nas-01.lan"))
        assertTrue(SmbConfigUtils.isValidRemoteName("NAS Share"))
        assertFalse(SmbConfigUtils.isValidRemoteName(""))
        assertFalse(SmbConfigUtils.isValidRemoteName("-bad"))
        assertFalse(SmbConfigUtils.isValidRemoteName(" leadspace"))
        assertFalse(SmbConfigUtils.isValidRemoteName("trailspace "))
        assertFalse(SmbConfigUtils.isValidRemoteName("bad:name"))

        assertTrue(SmbConfigUtils.isValidPort(""))
        assertTrue(SmbConfigUtils.isValidPort("445"))
        assertTrue(SmbConfigUtils.isValidPort("65535"))
        assertFalse(SmbConfigUtils.isValidPort("0"))
        assertFalse(SmbConfigUtils.isValidPort("65536"))
        assertFalse(SmbConfigUtils.isValidPort("abc"))
    }

    @Test
    fun sanitizeAndNormalizeHelpers() {
        assertEquals("My_NAS", SmbConfigUtils.sanitizeRemoteNameSuggestion("My:NAS"))
        assertEquals("smb", SmbConfigUtils.sanitizeRemoteNameSuggestion("---"))
        assertEquals("Backups$", SmbConfigUtils.normalizeShareName(" /Backups$/ "))
        assertEquals("Share", SmbConfigUtils.normalizeShareName("\\Share\\"))
    }

    @Test
    fun buildSmbConfigArgs_createAndGuest() {
        val createAuth = SmbConfigUtils.buildSmbConfigArgs(
            remoteName = "nas",
            isEdit = false,
            host = "192.168.1.10",
            port = "445",
            domain = "WORKGROUP",
            isGuest = false,
            user = "alice",
            newPassword = "pw",
            clearPassword = false,
            advancedOptions = mapOf("hide_special_share" to "true", "type" to "ignored")
        )
        assertFalse(createAuth.isUpdate)
        assertTrue(createAuth.needsObscure)
        assertEquals(
            listOf(
                "nas", "smb", "host", "192.168.1.10", "port", "445",
                "domain", "WORKGROUP", "user", "alice", "pass", "pw",
                "hide_special_share", "true"
            ),
            createAuth.args
        )

        val createGuest = SmbConfigUtils.buildSmbConfigArgs(
            remoteName = "guestnas",
            isEdit = false,
            host = "192.168.1.11",
            port = "",
            domain = "",
            isGuest = true,
            user = "ignoredUser",
            newPassword = "ignoredPassword",
            clearPassword = false
        )
        assertFalse(createGuest.needsObscure)
        assertEquals(
            listOf("guestnas", "smb", "host", "192.168.1.11", "user", "guest"),
            createGuest.args
        )
    }

    @Test
    fun buildSmbConfigArgs_editPreservesChangesAndClearsPasswords() {
        val keepPass = SmbConfigUtils.buildSmbConfigArgs(
            remoteName = "nas",
            isEdit = true,
            host = "192.168.1.20",
            port = "",
            domain = "WORKGROUP",
            isGuest = false,
            user = "alice",
            newPassword = "",
            clearPassword = false,
            advancedOptions = mapOf(Rclone.RCLONE_CONFIG_NAME_KEY to "nas", "use_kerberos" to "false")
        )
        assertTrue(keepPass.isUpdate)
        assertFalse(keepPass.needsObscure)
        assertFalse(keepPass.args.contains("pass"))
        assertFalse(keepPass.args.contains(Rclone.RCLONE_CONFIG_NAME_KEY))

        val changePass = SmbConfigUtils.buildSmbConfigArgs(
            remoteName = "nas",
            isEdit = true,
            host = "192.168.1.20",
            port = "1445",
            domain = "WORKGROUP",
            isGuest = false,
            user = "alice",
            newPassword = "newsecret",
            clearPassword = false
        )
        assertTrue(changePass.needsObscure)
        val passIdx = changePass.args.indexOf("pass")
        assertTrue(passIdx >= 0)
        assertEquals("newsecret", changePass.args[passIdx + 1])

        val clearPass = SmbConfigUtils.buildSmbConfigArgs(
            remoteName = "nas",
            isEdit = true,
            host = "192.168.1.20",
            port = "",
            domain = "",
            isGuest = false,
            user = "alice",
            newPassword = "ignored",
            clearPassword = true
        )
        assertFalse(clearPass.needsObscure)
        val clearIdx = clearPass.args.indexOf("pass")
        assertTrue(clearIdx >= 0)
        assertEquals("", clearPass.args[clearIdx + 1])
    }

    @Test
    fun buildSmbTestEnvVars_buildsCorrectEnvVariables() {
        val env = SmbConfigUtils.buildSmbTestEnvVars(
            host = "192.168.1.50",
            port = "445",
            domain = "HOME",
            isGuest = false,
            user = "alice",
            obscuredPassword = "OBSCURED_VALUE",
            advancedOptions = mapOf("hide_special_share" to "true", "host" to "override")
        )
        assertTrue(env.contains("RCLONE_CONFIG_ROUNDSYNCSMBTEST_TYPE=smb"))
        assertTrue(env.contains("RCLONE_CONFIG_ROUNDSYNCSMBTEST_HOST=192.168.1.50"))
        assertTrue(env.contains("RCLONE_CONFIG_ROUNDSYNCSMBTEST_PORT=445"))
        assertTrue(env.contains("RCLONE_CONFIG_ROUNDSYNCSMBTEST_DOMAIN=HOME"))
        assertTrue(env.contains("RCLONE_CONFIG_ROUNDSYNCSMBTEST_USER=alice"))
        assertTrue(env.contains("RCLONE_CONFIG_ROUNDSYNCSMBTEST_PASS=OBSCURED_VALUE"))
        assertTrue(env.contains("RCLONE_CONFIG_ROUNDSYNCSMBTEST_HIDE_SPECIAL_SHARE=true"))
        assertEquals(1, env.count { it.startsWith("RCLONE_CONFIG_ROUNDSYNCSMBTEST_HOST=") })
    }

    @Test
    fun classifySmbError_recognizesCommonFailures() {
        assertEquals(
            SmbErrorCategory.AUTH_FAILED,
            SmbConfigUtils.classifySmbError("couldn't connect SMB: The attempted logon is invalid")
        )
        assertEquals(
            SmbErrorCategory.CONNECTION_REFUSED,
            SmbConfigUtils.classifySmbError("dial tcp 192.168.1.5:445: connect: connection refused")
        )
        assertEquals(
            SmbErrorCategory.TIMEOUT,
            SmbConfigUtils.classifySmbError("dial tcp 192.168.1.5:445: i/o timeout")
        )
        assertEquals(
            SmbErrorCategory.HOST_UNRESOLVED,
            SmbConfigUtils.classifySmbError("lookup bad.local: no such host")
        )
        assertEquals(
            SmbErrorCategory.SHARE_NOT_FOUND,
            SmbConfigUtils.classifySmbError("STATUS_BAD_NETWORK_NAME")
        )
        assertEquals(
            SmbErrorCategory.ACCESS_DENIED,
            SmbConfigUtils.classifySmbError("STATUS_ACCESS_DENIED")
        )
        assertEquals(
            SmbErrorCategory.UNKNOWN,
            SmbConfigUtils.classifySmbError("something unexpected happened")
        )
    }

    @Test
    fun parseSharesFromLsjson_extractsSortedDirectoriesOnly() {
        val json = """
            [
              {"Path":"Public","Name":"Public","IsDir":true},
              {"Path":"note.txt","Name":"note.txt","IsDir":false},
              {"Path":"backups","Name":"backups","IsDir":true},
              {"Path":"Media","Name":"Media","IsDir":true}
            ]
        """.trimIndent()
        assertEquals(listOf("backups", "Media", "Public"), SmbConfigUtils.parseSharesFromLsjson(json))
        assertEquals(emptyList<String>(), SmbConfigUtils.parseSharesFromLsjson(""))
        assertEquals(emptyList<String>(), SmbConfigUtils.parseSharesFromLsjson("not-json"))
    }
}
