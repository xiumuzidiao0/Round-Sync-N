package ca.pkay.rcloneexplorer.Preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class FilePreviewClassifierTest {

    @Test
    fun classify_commonSupportedFormats() {
        assertEquals(FilePreviewType.IMAGE, FilePreviewClassifier.classify("photo.JPG", "application/octet-stream"))
        assertEquals(FilePreviewType.IMAGE, FilePreviewClassifier.classify("banner.webp", null))
        assertEquals(FilePreviewType.IMAGE, FilePreviewClassifier.classify("noext", "image/png"))

        assertEquals(FilePreviewType.PDF, FilePreviewClassifier.classify("manual.pdf", null))
        assertEquals(FilePreviewType.PDF, FilePreviewClassifier.classify("doc", "application/pdf"))

        assertEquals(FilePreviewType.MARKDOWN, FilePreviewClassifier.classify("README.md", "text/plain"))
        assertEquals(FilePreviewType.MARKDOWN, FilePreviewClassifier.classify("notes.markdown", null))

        assertEquals(FilePreviewType.TEXT, FilePreviewClassifier.classify("config.json", null))
        assertEquals(FilePreviewType.TEXT, FilePreviewClassifier.classify("Main.kt", "application/octet-stream"))
        assertEquals(FilePreviewType.TEXT, FilePreviewClassifier.classify("Dockerfile", null))
        assertEquals(FilePreviewType.TEXT, FilePreviewClassifier.classify("LICENSE", ""))
        assertEquals(FilePreviewType.TEXT, FilePreviewClassifier.classify("vector.svg", "image/svg+xml"))

        assertEquals(FilePreviewType.VIDEO, FilePreviewClassifier.classify("movie.mp4", null))
        assertEquals(FilePreviewType.VIDEO, FilePreviewClassifier.classify("clip.mkv", "application/octet-stream"))

        assertEquals(FilePreviewType.AUDIO, FilePreviewClassifier.classify("song.flac", null))
        assertEquals(FilePreviewType.AUDIO, FilePreviewClassifier.classify("voice.m4a", "audio/mp4"))

        assertEquals(FilePreviewType.ARCHIVE, FilePreviewClassifier.classify("backup.zip", null))
        assertEquals(FilePreviewType.ARCHIVE, FilePreviewClassifier.classify("app-release.apk", "application/vnd.android.package-archive"))
        assertEquals(FilePreviewType.ARCHIVE, FilePreviewClassifier.classify("book.epub", null))
    }

    @Test
    fun classify_unsupportedFormatsTriggerFallback() {
        assertEquals(FilePreviewType.UNSUPPORTED, FilePreviewClassifier.classify("report.docx", null))
        assertEquals(FilePreviewType.UNSUPPORTED, FilePreviewClassifier.classify("sheet.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        assertEquals(FilePreviewType.UNSUPPORTED, FilePreviewClassifier.classify("archive.7z", "application/x-7z-compressed"))
        assertEquals(FilePreviewType.UNSUPPORTED, FilePreviewClassifier.classify("archive.rar", "application/vnd.rar"))
        assertEquals(FilePreviewType.UNSUPPORTED, FilePreviewClassifier.classify("disk.iso", "application/octet-stream"))
        assertEquals(FilePreviewType.UNSUPPORTED, FilePreviewClassifier.classify("unknown_binary", "application/octet-stream"))
        assertFalse(FilePreviewClassifier.isBuiltInSupported("report.docx", null))
        assertTrue(FilePreviewClassifier.isBuiltInSupported("photo.png", null))
    }

    @Test
    fun resolveExternalMimeType_mapsKnownAndFallbackExtensions() {
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            FilePreviewClassifier.resolveExternalMimeType("report.docx", "application/octet-stream")
        )
        assertEquals(
            "application/vnd.android.package-archive",
            FilePreviewClassifier.resolveExternalMimeType("roundsyncn.apk", null)
        )
        assertEquals(
            "image/png",
            FilePreviewClassifier.resolveExternalMimeType("noext", "image/png; charset=binary")
        )
        assertEquals(
            "*/*",
            FilePreviewClassifier.resolveExternalMimeType("mystery.zzz", "application/octet-stream")
        )
    }

    @Test
    fun decodeTextBytes_handlesUtf8BomUtf16AndGb18030() {
        val utf8WithBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "你好 Round Sync N".toByteArray(StandardCharsets.UTF_8)
        assertEquals("你好 Round Sync N", FilePreviewClassifier.decodeTextBytes(utf8WithBom))

        val utf16LeWithBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "Hello 世界".toByteArray(StandardCharsets.UTF_16LE)
        assertEquals("Hello 世界", FilePreviewClassifier.decodeTextBytes(utf16LeWithBom))

        val gbkBytes = "中文日志测试：连接成功".toByteArray(Charset.forName("GB18030"))
        assertEquals("中文日志测试：连接成功", FilePreviewClassifier.decodeTextBytes(gbkBytes))
    }

    @Test
    fun formatHelpers_andTextFallbackThreshold() {
        assertEquals("512 B", FilePreviewClassifier.formatFileSize(512L))
        assertEquals("1.5 KB", FilePreviewClassifier.formatFileSize(1536L))
        assertEquals("01:05", FilePreviewClassifier.formatDuration(65_000L))
        assertEquals("1:01:05", FilePreviewClassifier.formatDuration(3_665_000L))
        assertEquals(".DOCX", FilePreviewClassifier.formatDisplayType("a/b/file.docx", null))

        assertTrue(FilePreviewClassifier.canAttemptTextFallback(0L))
        assertTrue(FilePreviewClassifier.canAttemptTextFallback(FilePreviewClassifier.MAX_TEXT_PREVIEW_BYTES))
        assertFalse(FilePreviewClassifier.canAttemptTextFallback(FilePreviewClassifier.MAX_TEXT_PREVIEW_BYTES + 1L))
        assertFalse(FilePreviewClassifier.canAttemptTextFallback(-1L))
    }
}
