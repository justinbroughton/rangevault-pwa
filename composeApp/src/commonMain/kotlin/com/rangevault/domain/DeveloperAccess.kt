package com.rangevault.domain

/**
 * Gates developer-only testing utilities (e.g., New-User Sandbox, location permission simulation,
 * and onboarding prompt resets) to verified developer Google accounts using SHA-256 email hashes.
 */
object DeveloperAccess {
    private val DEVELOPER_EMAIL_SHA256 = setOf(
        "f092fb051b9de7e48c5c00dbdbf14e9688ff3bab5bfa48839bf6d4cfcae990b8",
        "a5e5773336934a3eaee6632a204b9695d28856003100a6a78e44abb50edf1e24"
    )

    fun isDeveloperEmail(email: String?): Boolean {
        val normalized = email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        return Sha256.hashHex(normalized) in DEVELOPER_EMAIL_SHA256
    }
}
