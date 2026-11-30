package ca.pkay.rcloneexplorer.RemoteConfig

import ca.pkay.rcloneexplorer.rclone.Provider
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderListSortingTest {

    @Test
    fun sortProviders_placesFeaturedProvidersFirstThenAlphabetical() {
        val input = listOf(
            Provider("s3"),
            Provider("openlist"),
            Provider("drive"),
            Provider("sftp"),
            Provider("alias"),
            Provider("webdav"),
            Provider("ftps"),
            Provider("onedrive"),
            Provider("ftp"),
            Provider("smb")
        )

        val sortedNames = ProviderListFragment.sortProviders(input).map { it.name }
        assertEquals(
            listOf("webdav", "smb", "openlist", "ftp", "ftps", "sftp", "alias", "drive", "onedrive", "s3"),
            sortedNames
        )
    }

    @Test
    fun sortProviders_handlesSubsetAndCaseInsensitivity() {
        val input = listOf(
            Provider("ftp"),
            Provider("SMB"),
            Provider("box"),
            Provider("SFTP"),
            Provider("OpenList")
        )

        val sortedNames = ProviderListFragment.sortProviders(input).map { it.name }
        assertEquals(
            listOf("SMB", "OpenList", "ftp", "SFTP", "box"),
            sortedNames
        )
    }

    @Test
    fun prepareProviders_injectsVirtualFtpsWhenFtpPresentAndFormatsName() {
        val withFtp = ProviderListFragment.prepareProviders(
            listOf(Provider("s3"), Provider("ftp"), Provider("sftp"), Provider("webdav"))
        )
        assertEquals(listOf("webdav", "ftp", "ftps", "sftp", "s3"), withFtp.map { it.name })
        assertEquals("FTPS", withFtp.first { it.name == "ftps" }.getNameCapitalized())

        // Does not duplicate if ftps already exists
        val alreadyHasFtps = ProviderListFragment.prepareProviders(
            listOf(Provider("ftp"), Provider("ftps"))
        )
        assertEquals(listOf("ftp", "ftps"), alreadyHasFtps.map { it.name })

        // Does not inject ftps if ftp is absent
        val withoutFtp = ProviderListFragment.prepareProviders(
            listOf(Provider("webdav"), Provider("s3"))
        )
        assertEquals(listOf("webdav", "s3"), withoutFtp.map { it.name })
    }
}
