package com.menure.app.data.local.entity

import androidx.room.Entity

@Entity(
    tableName = "home_sections",
    primaryKeys = ["sectionType", "albumId"],
)
data class HomeSectionEntity(
    val sectionType: String,
    val albumId: String,
    val position: Int,
)
