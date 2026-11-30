package ca.pkay.rcloneexplorer.RemoteConfig

import java.util.Locale

enum class ConnectionDiagnosticKind {
    NONE,
    SELF_SIGNED_CERT,
    FTP_TLS_MISMATCH,
    AUTH_FAILED,
    HOST_UNREACHABLE
}

/**
 * Classifies common rclone connection test errors into actionable diagnostics for the UI.
 */
object RemoteConnectionDiagnostics {

    @JvmStatic
    fun classifyError(stderr: String, providerName: String): ConnectionDiagnosticKind {
        val lower = stderr.lowercase(Locale.ROOT)
        if (lower.isBlank()) return ConnectionDiagnosticKind.NONE

        if (lower.contains("x509:") ||
            lower.contains("unknown authority") ||
            lower.contains("certificate signed by unknown") ||
            lower.contains("tls: failed to verify certificate") ||
            lower.contains("self-signed")
        ) {
            return ConnectionDiagnosticKind.SELF_SIGNED_CERT
        }

        if (providerName.equals("ftp", ignoreCase = true) && (
                lower.contains("first record does not look like a tls") ||
                    lower.contains("534 ") ||
                    lower.contains("530 non-anonymous") ||
                    lower.contains("tls:") ||
                    (lower.contains("eof") && lower.contains("ftp"))
                )
        ) {
            return ConnectionDiagnosticKind.FTP_TLS_MISMATCH
        }

        if (lower.contains("401 ") ||
            lower.contains("401 unauthorized") ||
            lower.contains("403 ") ||
            lower.contains("530 ") ||
            lower.contains("authentication failed") ||
            lower.contains("unable to authenticate") ||
            lower.contains("login incorrect") ||
            lower.contains("invalid credentials") ||
            lower.contains("permission denied")
        ) {
            return ConnectionDiagnosticKind.AUTH_FAILED
        }

        if (lower.contains("connection refused") ||
            lower.contains("no such host") ||
            lower.contains("i/o timeout") ||
            lower.contains("network is unreachable") ||
            lower.contains("context deadline exceeded") ||
            lower.contains("connection timed out")
        ) {
            return ConnectionDiagnosticKind.HOST_UNREACHABLE
        }

        return ConnectionDiagnosticKind.NONE
    }
}
