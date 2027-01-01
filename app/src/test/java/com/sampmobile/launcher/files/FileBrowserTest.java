package com.sampmobile.launcher.files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;

public class FileBrowserTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void listsFoldersFirstAndFilters() throws Exception {
        File root = tmp.newFolder("root");
        new File(root, "b.txt").createNewFile();
        new File(root, "Alpha.cfg").createNewFile();
        new File(root, "zdir").mkdir();
        FileBrowser browser = new FileBrowser(root);
        assertEquals("zdir", browser.list(root, "").get(0).getName());
        assertEquals("Alpha.cfg", browser.list(root, "").get(1).getName());
        assertEquals(1, browser.list(root, "ALPHA").size());
    }

    @Test
    public void refusesPathsOutsideRoot() throws Exception {
        File root = tmp.newFolder("root");
        File outside = tmp.newFile("outside.txt");
        FileBrowser browser = new FileBrowser(root);
        assertFalse(browser.delete(outside));
        assertFalse(browser.delete(new File(root, "..")));
        assertFalse(browser.delete(root));
        assertFalse(browser.createFolder(root, "../x"));
        assertTrue(browser.list(tmp.getRoot(), "").isEmpty());
        assertTrue(outside.exists());
    }

    @Test
    public void deletingASymlinkKeepsItsTarget() throws Exception {
        File root = tmp.newFolder("root");
        File outside = tmp.newFolder("outside");
        File kept = new File(outside, "keep.txt");
        kept.createNewFile();
        File link = new File(root, "link");
        Files.createSymbolicLink(link.toPath(), outside.toPath());
        assertTrue(new FileBrowser(root).delete(link));
        assertTrue(kept.exists());
    }

    @Test
    public void renameDoesNotOverwrite() throws Exception {
        File root = tmp.newFolder("root");
        File a = new File(root, "a");
        a.createNewFile();
        new File(root, "b").createNewFile();
        FileBrowser browser = new FileBrowser(root);
        assertFalse(browser.rename(a, "b"));
        assertTrue(browser.rename(a, "c"));
    }

    @Test
    public void importKeepsExistingFilesAndCleansUpOnFailure() throws Exception {
        File root = tmp.newFolder("root");
        FileBrowser browser = new FileBrowser(root);
        browser.importStream(root, "a.lua", new ByteArrayInputStream("1".getBytes()));
        File second = browser.importStream(root, "a.lua", new ByteArrayInputStream("22".getBytes()));
        assertEquals("a (2).lua", second.getName());
        assertEquals(1, new File(root, "a.lua").length());
        try {
            browser.importStream(root, "bad.bin", new InputStream() {
                @Override
                public int read() throws IOException {
                    throw new IOException("broken");
                }
            });
        } catch (IOException expected) {
            assertEquals(2, root.list().length);
            return;
        }
        throw new AssertionError("import should have failed");
    }
}
