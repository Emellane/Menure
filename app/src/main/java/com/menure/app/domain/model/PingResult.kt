package com.menure.app.domain.model

data class PingResult(
    val apiVersion: String,
    val serverType: String?,
    val serverVersion: String?,
    val openSubsonic: Boolean,
)
