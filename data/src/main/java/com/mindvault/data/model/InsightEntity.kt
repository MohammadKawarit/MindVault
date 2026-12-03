package com.mindvault.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.mindvault.domain.model.RelatedContent

@Entity(tableName = "insights")
data class InsightEntity(
    @PrimaryKey val id: String,
    val title: String,
    val summary: String,
    val relatedContent: List<RelatedContent>,
    val timestamp: Long
)
