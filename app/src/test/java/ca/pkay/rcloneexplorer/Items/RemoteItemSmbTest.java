package ca.pkay.rcloneexplorer.Items;

import org.junit.Test;

import ca.pkay.rcloneexplorer.R;
import ca.pkay.rcloneexplorer.RemoteConfig.SmbConfigUtils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RemoteItemSmbTest {

    @Test
    public void smbRemotePropertiesAndIcon() {
        RemoteItem smb = new RemoteItem("nas", "smb");

        assertEquals(RemoteItem.SMB, smb.getType());
        assertEquals("smb", smb.getTypeReadable());
        assertTrue(smb.isRemoteType(RemoteItem.SMB));
        assertFalse(smb.hasLinkSupport());
        assertTrue(smb.hasSyncSupport());
        assertFalse(smb.hasTrashCan());
        assertFalse(smb.isOAuth());
        assertEquals(R.drawable.ic_smb, smb.getRemoteIcon());
    }

    @Test
    public void isAtSmbServerRootChecksDirectSmbOnly() {
        RemoteItem smb = new RemoteItem("nas", "smb");
        assertTrue(SmbConfigUtils.isAtSmbServerRoot(smb, "//nas"));
        assertTrue(SmbConfigUtils.isAtSmbServerRoot(smb, ""));
        assertTrue(SmbConfigUtils.isAtSmbServerRoot(smb, "/"));
        assertFalse(SmbConfigUtils.isAtSmbServerRoot(smb, "Media"));
        assertFalse(SmbConfigUtils.isAtSmbServerRoot(smb, "Media/Photos"));

        RemoteItem aliasSmb = new RemoteItem("nasAlias", "smb").setIsAlias(true);
        assertFalse(SmbConfigUtils.isAtSmbServerRoot(aliasSmb, "//nasAlias"));

        RemoteItem sftp = new RemoteItem("box", "sftp");
        assertFalse(SmbConfigUtils.isAtSmbServerRoot(sftp, "//box"));
    }
}
