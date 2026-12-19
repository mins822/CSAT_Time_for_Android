package com.example.data.model.planner

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "planner_items",
    indices = [
        Index(value = ["year", "month", "day"], unique = true)
    ]
)
data class PlannerItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val year: Int,
    val month: Int,
    val day: Int,
    val content: String,
    val isHighlighted: Boolean = false,
    val colorHex: String = ""
) {
    fun toPlannerDate(): PlannerDate = PlannerDate(year = year, month = month, day = day)
}
