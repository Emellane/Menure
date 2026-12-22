package com.menure.app.data.remote.auth

import java.security.MessageDigest
import java.security.SecureRandom

object SubsonicAuthHelper {
    const val API_VERSION = "1.16.1"
    const val CLIENT_NAME = "Menure"
    const val FORMAT_JSON = "json"
    private const val SALT_CHARS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val SALT_LENGTH = 12

    private val secureRandom = SecureRandom()

    fun generateSalt(length: Int = SALT_LENGTH): String {
        val chars = CharArray(length)
        for (i in 0 until length) {
            chars[i] = SALT_CHARS[secureRandom.nextInt(SALT_CHARS.length)]
        }
        return String(chars)
    }

    fun computeToken(password: String, salt: String): String {
        val digest = MessageDigest.getInstance("MD5")
            .digest((password + salt).toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte ->
            "%02x".format(byte)
        }
    }

    fun buildAuthParams(
        username: String,
        password: String,
        salt: String = generateSalt(),
    ): Map<String, String> = mapOf(
        "u" to username,
        "t" to computeToken(password, salt),
        "s" to salt,
        "v" to API_VERSION,
        "c" to CLIENT_NAME,
        "f" to FORMAT_JSON,
    )
}
