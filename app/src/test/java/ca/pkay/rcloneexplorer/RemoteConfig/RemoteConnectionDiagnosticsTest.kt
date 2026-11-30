package ca.pkay.rcloneexplorer.RemoteConfig

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteConnectionDiagnosticsTest {

    @Test
    fun classifiesCommonProtocolAndAuthFailures() {
        assertEquals(
            ConnectionDiagnosticKind.SELF_SIGNED_CERT,
            RemoteConnectionDiagnostics.classifyError(
                "x509: certificate signed by unknown authority",
                "webdav"
            )
        )
        assertEquals(
            ConnectionDiagnosticKind.FTP_TLS_MISMATCH,
            RemoteConnectionDiagnostics.classifyError(
                "tls: first record does not look like a TLS handshake",
                "ftp"
            )
        )
        assertEquals(
            ConnectionDiagnosticKind.NONE,
            RemoteConnectionDiagnostics.classifyError(
                "tls: handshake error",
                "webdav"
            )
        )
        assertEquals(
            ConnectionDiagnosticKind.AUTH_FAILED,
            RemoteConnectionDiagnostics.classifyError(
                "ssh: unable to authenticate, attempted methods [none password]",
                "sftp"
            )
        )
        assertEquals(
            ConnectionDiagnosticKind.AUTH_FAILED,
            RemoteConnectionDiagnostics.classifyError(
                "HTTP error 401 Unauthorized",
                "webdav"
            )
        )
        assertEquals(
            ConnectionDiagnosticKind.HOST_UNREACHABLE,
            RemoteConnectionDiagnostics.classifyError(
                "dial tcp 192.168.1.50:445: connect: connection refused",
                "smb"
            )
        )
        assertEquals(
            ConnectionDiagnosticKind.NONE,
            RemoteConnectionDiagnostics.classifyError("   ", "sftp")
        )
    }
}
