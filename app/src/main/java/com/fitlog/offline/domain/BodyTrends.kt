package com.fitlog.offline.domain

import com.fitlog.offline.data.BodyRecordEntity

object BodyTrends {
    /** Missing days stay missing; seven measurements are not necessarily seven days. */
    fun recentWeek(records: List<BodyRecordEntity>, today: Long): List<BodyRecordEntity> =
        records.filter { it.dateEpochDay in (today - 6)..today }.sortedBy { it.dateEpochDay }
}
