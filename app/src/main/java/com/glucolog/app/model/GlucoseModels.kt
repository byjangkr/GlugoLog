package com.glucolog.app.model

import java.time.LocalDateTime

const val GLUCOSE_THRESHOLD_MG_DL = 140
const val DEFAULT_ONE_HOUR_THRESHOLD = 140
const val DEFAULT_TWO_HOUR_THRESHOLD = 120
const val DEFAULT_FASTING_THRESHOLD = 95

enum class ViewMode(val label: String) {
    DAILY("일별"),
    WEEKLY("주별"),
    MONTHLY("월별"),
    CUSTOM_RANGE("기간")
}

enum class ThresholdViewMode(val label: String) {
    ONE_HOUR("1시간 뒤"),
    TWO_HOUR("2시간 뒤"),
    BY_TIMING("시점별 자동")
}

data class ThresholdConfig(
    val oneHourLimitMgDl: Int = DEFAULT_ONE_HOUR_THRESHOLD,
    val twoHourLimitMgDl: Int = DEFAULT_TWO_HOUR_THRESHOLD,
    val fastingLimitMgDl: Int = DEFAULT_FASTING_THRESHOLD,
    val activeMode: ThresholdViewMode = ThresholdViewMode.ONE_HOUR
) {
    fun chartPrimaryLineMgDl(): Int = when (activeMode) {
        ThresholdViewMode.ONE_HOUR -> oneHourLimitMgDl
        ThresholdViewMode.TWO_HOUR -> twoHourLimitMgDl
        ThresholdViewMode.BY_TIMING -> oneHourLimitMgDl
    }

    fun chartSecondaryLineMgDl(): Int? = when (activeMode) {
        ThresholdViewMode.BY_TIMING -> twoHourLimitMgDl
        else -> null
    }

    fun chartFastingLineMgDl(): Int = fastingLimitMgDl

    fun thresholdFor(record: GlucoseRecord): Int {
        if (record.timing == MealTiming.FASTING) return fastingLimitMgDl
        return when (activeMode) {
            ThresholdViewMode.ONE_HOUR -> oneHourLimitMgDl
            ThresholdViewMode.TWO_HOUR -> twoHourLimitMgDl
            ThresholdViewMode.BY_TIMING -> when {
                record.postMealHours == 2 || record.timing == MealTiming.BEDTIME -> twoHourLimitMgDl
                else -> oneHourLimitMgDl
            }
        }
    }

    fun thresholdContextLabel(record: GlucoseRecord): String {
        if (record.timing == MealTiming.FASTING) return "공복 기준 $fastingLimitMgDl"
        return when (activeMode) {
            ThresholdViewMode.ONE_HOUR -> "1시간 뒤 기준 $oneHourLimitMgDl"
            ThresholdViewMode.TWO_HOUR -> "2시간 뒤 기준 $twoHourLimitMgDl"
            ThresholdViewMode.BY_TIMING -> when {
                record.postMealHours == 2 || record.timing == MealTiming.BEDTIME -> "2시간 뒤 기준 $twoHourLimitMgDl"
                else -> "1시간 뒤 기준 $oneHourLimitMgDl"
            }
        }
    }

    fun activeRuleHeadline(): String = when (activeMode) {
        ThresholdViewMode.ONE_HOUR -> "기준선 ${oneHourLimitMgDl} mg/dL (1시간 뒤)"
        ThresholdViewMode.TWO_HOUR -> "기준선 ${twoHourLimitMgDl} mg/dL (2시간 뒤)"
        ThresholdViewMode.BY_TIMING -> "1시간 ${oneHourLimitMgDl} / 2시간 ${twoHourLimitMgDl} / 공복 ${fastingLimitMgDl}"
    }
}

enum class MealTiming(
    val label: String,
    val shortLabel: String,
    val emoji: String
) {
    FASTING("공복", "공복", "🌅"),
    POST_BREAKFAST("아침 식후", "아침", "🥣"),
    POST_LUNCH("점심 식후", "점심", "🍱"),
    SNACK("간식 후", "간식", "🍎"),
    POST_DINNER("저녁 식후", "저녁", "🍲"),
    BEDTIME("취침 전", "취침전", "🌙")
}

data class MealDetail(
    val title: String,
    val foods: List<String>,
    val carbsGrams: Int? = null,
    val caloriesKcal: Int? = null,
    val note: String = ""
)

data class GlucoseRecord(
    val id: String,
    val timestamp: LocalDateTime,
    val glucoseMgDl: Int,
    val timing: MealTiming,
    val meal: MealDetail?,
    val postMealHours: Int? = null
) {
    val isOverThreshold: Boolean
        get() = glucoseMgDl > GLUCOSE_THRESHOLD_MG_DL

    val deltaFromThreshold: Int
        get() = glucoseMgDl - GLUCOSE_THRESHOLD_MG_DL

    fun isOver(thresholdMgDl: Int): Boolean = glucoseMgDl > thresholdMgDl

    fun deltaFrom(thresholdMgDl: Int): Int = glucoseMgDl - thresholdMgDl

    val timingDisplayLabel: String
        get() = when {
            timing == MealTiming.FASTING || timing == MealTiming.BEDTIME -> timing.label
            postMealHours != null -> "${timing.label} ${postMealHours}시간"
            else -> timing.label
        }
}

data class PeriodSummary(
    val average: Int,
    val min: Int,
    val max: Int,
    val totalCount: Int,
    val overThresholdCount: Int,
    val withinThresholdRatePercent: Int,
    val thresholdLabel: String = "${GLUCOSE_THRESHOLD_MG_DL} 이하 안정"
)

enum class DataSourceMode(val label: String) {
    MOCK_PREVIEW("가상 데이터 (프로토타입)"),
    GOOGLE_DRIVE("Google Drive 연동")
}

data class DriveSyncConfig(
    val mode: DataSourceMode = DataSourceMode.MOCK_PREVIEW,
    val driveFileName: String = "0-식단_혈당_기록표_20261024-1130.xlsx",
    val driveFileId: String = "",
    val persistedDocumentUri: String = "",
    val accountEmail: String = "연결 안 됨 (링크/파일 선택 사용)",
    val lastSyncedLabel: String = "로컬 가상 데이터 로드됨"
) {
    val canAutoRefresh: Boolean
        get() = mode == DataSourceMode.GOOGLE_DRIVE &&
            (driveFileId.isNotBlank() || persistedDocumentUri.isNotBlank())
}
