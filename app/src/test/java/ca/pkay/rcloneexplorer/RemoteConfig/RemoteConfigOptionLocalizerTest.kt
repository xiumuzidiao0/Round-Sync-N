package ca.pkay.rcloneexplorer.RemoteConfig

import ca.pkay.rcloneexplorer.rclone.OptionExampleItem
import ca.pkay.rcloneexplorer.rclone.Provider
import ca.pkay.rcloneexplorer.rclone.ProviderOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteConfigOptionLocalizerTest {

    @Test
    fun allWebdavOptionsHaveLocalizedResources() {
        val allWebdavOptionKeys = listOf(
            "url",
            "vendor",
            "user",
            "pass",
            "bearer_token",
            "bearer_token_command",
            "encoding",
            "headers",
            "pacer_min_sleep",
            "nextcloud_chunk_size",
            "owncloud_exclude_shares",
            "owncloud_exclude_mounts",
            "unix_socket",
            "auth_redirect",
            "description"
        )

        for (key in allWebdavOptionKeys) {
            val res = RemoteConfigOptionLocalizer.getOptionResources("webdav", key)
            assertNotNull("Missing localization resources for $key", res)
            assertNotEquals("Missing titleRes for $key", 0, res!!.titleRes)
            assertNotEquals("Missing helpRes for $key", 0, res.helpRes)
        }

        val boolKeys = listOf(
            "owncloud_exclude_shares",
            "owncloud_exclude_mounts",
            "auth_redirect"
        )
        for (key in boolKeys) {
            val res = RemoteConfigOptionLocalizer.getOptionResources("webdav", key)!!
            assertNotEquals("Missing checkboxLabelRes for $key", 0, res.checkboxLabelRes)
        }

        val vendorRes = RemoteConfigOptionLocalizer.getOptionResources("WebDAV", "vendor")!!
        val expectedVendors = listOf(
            "fastmail",
            "nextcloud",
            "owncloud",
            "infinitescale",
            "sharepoint",
            "sharepoint-ntlm",
            "rclone",
            "other"
        )
        assertEquals(expectedVendors.size, vendorRes.exampleLabelRes.size)
        for (vendor in expectedVendors) {
            assertTrue("Missing vendor label for $vendor", vendorRes.exampleLabelRes.containsKey(vendor))
            assertNotEquals("Zero string res for $vendor", 0, vendorRes.exampleLabelRes[vendor])
        }
    }

    @Test
    fun allOpenlistOptionsHaveLocalizedResources() {
        val allOpenlistOptionKeys = listOf(
            "url",
            "user",
            "pass",
            "token",
            "otp_code",
            "folder_password",
            "use_proxy",
            "as_task",
            "refresh",
            "list_page_size",
            "pacer_min_sleep",
            "encoding",
            "description"
        )

        for (key in allOpenlistOptionKeys) {
            val res = RemoteConfigOptionLocalizer.getOptionResources("openlist", key)
            assertNotNull("Missing OpenList localization resources for $key", res)
            assertNotEquals("Missing titleRes for $key", 0, res!!.titleRes)
            assertNotEquals("Missing helpRes for $key", 0, res.helpRes)
        }

        for (boolKey in listOf("use_proxy", "as_task", "refresh")) {
            val res = RemoteConfigOptionLocalizer.getOptionResources("openlist", boolKey)!!
            assertNotEquals("Missing checkboxLabelRes for $boolKey", 0, res.checkboxLabelRes)
        }
    }

    @Test
    fun mainstreamProviderSpecificOverridesAndExamplesExist() {
        val onedriveRegion = RemoteConfigOptionLocalizer.getOptionResources("onedrive", "region")!!
        assertEquals(4, onedriveRegion.exampleLabelRes.size)
        for (ex in listOf("global", "us", "de", "cn")) {
            assertTrue("Missing onedrive region example $ex", onedriveRegion.exampleLabelRes.containsKey(ex))
        }

        val driveScope = RemoteConfigOptionLocalizer.getOptionResources("drive", "scope")!!
        assertEquals(5, driveScope.exampleLabelRes.size)
        for (ex in listOf("drive", "drive.readonly", "drive.file", "drive.appfolder", "drive.metadata.readonly")) {
            assertTrue("Missing drive scope example $ex", driveScope.exampleLabelRes.containsKey(ex))
        }

        val s3Provider = RemoteConfigOptionLocalizer.getOptionResources("s3", "provider")!!
        for (ex in listOf("AWS", "Alibaba", "TencentCOS", "Cloudflare", "Qiniu", "HuaweiOBS", "Minio", "Other")) {
            assertTrue("Missing s3 provider example $ex", s3Provider.exampleLabelRes.containsKey(ex))
            assertNotEquals(0, s3Provider.exampleLabelRes[ex])
        }

        val cryptFn = RemoteConfigOptionLocalizer.getOptionResources("crypt", "filename_encryption")!!
        assertEquals(3, cryptFn.exampleLabelRes.size)
        for (ex in listOf("standard", "obfuscate", "off")) {
            assertTrue("Missing crypt filename_encryption example $ex", cryptFn.exampleLabelRes.containsKey(ex))
        }

        val specificChecks = listOf(
            "ftp" to "tls",
            "sftp" to "key_file",
            "pikpak" to "device_id",
            "iclouddrive" to "apple_id",
            "seafile" to "library",
            "protondrive" to "mailbox_password",
            "azureblob" to "sas_url",
            "union" to "upstreams",
            "local" to "copy_links"
        )
        for ((provider, option) in specificChecks) {
            val res = RemoteConfigOptionLocalizer.getOptionResources(provider, option)
            assertNotNull("Missing override for $provider.$option", res)
            assertNotEquals(0, res!!.titleRes)
            assertNotEquals(0, res.helpRes)
        }
    }

    @Test
    fun commonFallbackAndUnknownOptionHandling() {
        for (key in listOf("user", "pass", "endpoint", "description")) {
            val res = RemoteConfigOptionLocalizer.getOptionResources("koofr", key)
            assertNotNull("Expected common fallback for koofr.$key", res)
            assertNotEquals(0, res!!.titleRes)
        }

        assertNull(RemoteConfigOptionLocalizer.getOptionResources(null, "url"))
        assertNull(RemoteConfigOptionLocalizer.getOptionResources("", "url"))
        assertNull(RemoteConfigOptionLocalizer.getOptionResources("webdav", "non_existent_option"))
        assertNull(RemoteConfigOptionLocalizer.getOptionResources("koofr", "non_existent_option"))
    }

    @Test
    fun providerDescriptionsAndNamesAreCovered() {
        val majorProviders = listOf(
            "openlist",
            "webdav",
            "smb",
            "onedrive",
            "drive",
            "s3",
            "dropbox",
            "ftp",
            "sftp",
            "http",
            "pikpak",
            "iclouddrive",
            "mega",
            "box",
            "pcloud",
            "yandex",
            "b2",
            "seafile",
            "protondrive",
            "azureblob",
            "crypt",
            "alias",
            "union",
            "local"
        )
        for (p in majorProviders) {
            val descRes = RemoteConfigOptionLocalizer.PROVIDER_DESCRIPTIONS[p]
            assertNotNull("Missing description for provider $p", descRes)
            assertNotEquals(0, descRes!!)
        }

        assertEquals("OpenList", Provider("openlist").getNameCapitalized())
        assertEquals("OneDrive", Provider("onedrive").getNameCapitalized())
        assertEquals("WebDAV", Provider("webdav").getNameCapitalized())
        assertEquals("PikPak", Provider("pikpak").getNameCapitalized())
    }

    @Test
    fun buildExampleLabelMapsMapsLocalizedDisplayBackToRawValue() {
        val examples = listOf(
            OptionExampleItem("nextcloud", "Nextcloud", ""),
            OptionExampleItem("sharepoint-ntlm", "Sharepoint with NTLM authentication", ""),
            OptionExampleItem("other", "Other site/service or software", "")
        )
        val localizedLabels = mapOf(
            "nextcloud" to "Nextcloud (nextcloud)",
            "sharepoint-ntlm" to "SharePoint 本地部署 - NTLM (sharepoint-ntlm)",
            "other" to "其他站点 / 服务或软件 (other)"
        )

        val (rawToDisplay, displayToRaw) = RemoteConfigOptionLocalizer.buildExampleLabelMaps(examples) {
            localizedLabels[it.Value] ?: it.Value
        }

        assertEquals(
            listOf("nextcloud", "sharepoint-ntlm", "other"),
            rawToDisplay.keys.toList()
        )
        assertEquals("Nextcloud (nextcloud)", rawToDisplay["nextcloud"])
        assertEquals("其他站点 / 服务或软件 (other)", rawToDisplay["other"])
        assertEquals("nextcloud", displayToRaw["Nextcloud (nextcloud)"])
        assertEquals("sharepoint-ntlm", displayToRaw["SharePoint 本地部署 - NTLM (sharepoint-ntlm)"])
        assertEquals("other", displayToRaw["其他站点 / 服务或软件 (other)"])
    }

    @Test
    fun matchesSearchFilterSupportsLocalizedAndEnglishTerms() {
        val option = ProviderOption().apply {
            name = "auth_redirect"
            help = "Preserve authentication on redirect."
        }
        val localizedTitle = "重定向时保留认证信息"
        val localizedHelp = "服务器重定向到其他域名时继续保留 Authorization 请求头。"

        assertTrue(RemoteConfigOptionLocalizer.matchesSearchFilter("", option, localizedTitle, localizedHelp))
        assertTrue(RemoteConfigOptionLocalizer.matchesSearchFilter("   ", option, localizedTitle, localizedHelp))
        assertTrue(RemoteConfigOptionLocalizer.matchesSearchFilter("重定向", option, localizedTitle, localizedHelp))
        assertTrue(RemoteConfigOptionLocalizer.matchesSearchFilter("域名", option, localizedTitle, localizedHelp))
        assertTrue(RemoteConfigOptionLocalizer.matchesSearchFilter("AUTH_REDIRECT", option, localizedTitle, localizedHelp))
        assertTrue(RemoteConfigOptionLocalizer.matchesSearchFilter("Preserve", option, localizedTitle, localizedHelp))
        assertFalse(RemoteConfigOptionLocalizer.matchesSearchFilter("ChunkSize", option, localizedTitle, localizedHelp))
    }

    @Test
    fun exclusiveExampleClassificationAllowsCustomInputForNonExclusiveOptions() {
        val webdavVendor = ProviderOption().apply { name = "vendor"; exclusive = false }
        val onedriveRegion = ProviderOption().apply { name = "region"; exclusive = false }
        val cryptFn = ProviderOption().apply { name = "filename_encryption"; exclusive = false }
        val s3Provider = ProviderOption().apply { name = "provider"; exclusive = false }
        val explicitExclusive = ProviderOption().apply { name = "custom_mode"; exclusive = true }

        assertTrue(RemoteConfigOptionLocalizer.isExclusiveExampleOption("webdav", webdavVendor))
        assertTrue(RemoteConfigOptionLocalizer.isExclusiveExampleOption("onedrive", onedriveRegion))
        assertTrue(RemoteConfigOptionLocalizer.isExclusiveExampleOption("crypt", cryptFn))
        assertTrue(RemoteConfigOptionLocalizer.isExclusiveExampleOption("s3", s3Provider))
        assertTrue(RemoteConfigOptionLocalizer.isExclusiveExampleOption("other", explicitExclusive))

        val s3Endpoint = ProviderOption().apply { name = "endpoint"; exclusive = false }
        val s3Region = ProviderOption().apply { name = "region"; exclusive = false }
        val s3StorageClass = ProviderOption().apply { name = "storage_class"; exclusive = false }
        val seafileUrl = ProviderOption().apply { name = "url"; exclusive = false }
        val driveScope = ProviderOption().apply { name = "scope"; exclusive = false }
        val pcloudHost = ProviderOption().apply { name = "hostname"; exclusive = false }

        assertFalse(RemoteConfigOptionLocalizer.isExclusiveExampleOption("s3", s3Endpoint))
        assertFalse(RemoteConfigOptionLocalizer.isExclusiveExampleOption("s3", s3Region))
        assertFalse(RemoteConfigOptionLocalizer.isExclusiveExampleOption("s3", s3StorageClass))
        assertFalse(RemoteConfigOptionLocalizer.isExclusiveExampleOption("seafile", seafileUrl))
        assertFalse(RemoteConfigOptionLocalizer.isExclusiveExampleOption("drive", driveScope))
        assertFalse(RemoteConfigOptionLocalizer.isExclusiveExampleOption("pcloud", pcloudHost))
    }

    @Test
    fun formatSizeSuffixValueClearsEmptyNumericValue() {
        assertEquals("", RemoteConfigOptionLocalizer.formatSizeSuffixValue("", "M"))
        assertEquals("", RemoteConfigOptionLocalizer.formatSizeSuffixValue("   ", "G"))
        assertEquals("10M", RemoteConfigOptionLocalizer.formatSizeSuffixValue("10", "M"))
        assertEquals("5G", RemoteConfigOptionLocalizer.formatSizeSuffixValue(" 5 ", " G "))
        assertEquals("128", RemoteConfigOptionLocalizer.formatSizeSuffixValue("128", ""))
    }
}
