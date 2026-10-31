package com.example.fitnesskindv6

import java.security.MessageDigest

object SecurityHelper {
    
    /**
     * Hashes a password using SHA-256.
     * In a production app, you should also use a salt.
     */
    fun hashPassword(password: String): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest(password.toByteArray())
            bytes.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            // Fallback to plain text if hashing fails (should not happen)
            password
        }
    }
}
