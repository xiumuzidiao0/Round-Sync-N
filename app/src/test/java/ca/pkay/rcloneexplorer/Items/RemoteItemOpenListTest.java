package ca.pkay.rcloneexplorer.Items;

import org.junit.Test;

import ca.pkay.rcloneexplorer.R;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RemoteItemOpenListTest {

    @Test
    public void openlistRemotePropertiesAndIcon() {
        RemoteItem openlist = new RemoteItem("myopenlist", "openlist");

        assertEquals(RemoteItem.OPENLIST, openlist.getType());
        assertEquals("openlist", openlist.getTypeReadable());
        assertTrue(openlist.isRemoteType(RemoteItem.OPENLIST));
        assertTrue(openlist.hasLinkSupport());
        assertTrue(openlist.hasSyncSupport());
        assertEquals(R.drawable.ic_openlist, openlist.getRemoteIcon());
    }
}
