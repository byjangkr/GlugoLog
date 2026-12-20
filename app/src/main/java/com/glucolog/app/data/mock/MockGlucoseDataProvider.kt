package com.glucolog.app.data.mock

import com.glucolog.app.model.GlucoseRecord
import com.glucolog.app.model.MealDetail
import com.glucolog.app.model.MealTiming
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random

/**
 * 데이터베이스 구축 및 Google Drive 연동 전, 일별/주별/월별 그래프와
 * 수치 클릭 시 식단 상세 표현을 검증하기 위한 가상 데이터 생성기.
 */
class MockGlucoseDataProvider {

    private data class MealPreset(
        val timing: MealTiming,
        val hour: Int,
        val minute: Int,
        val baseGlucose: Int,
        val title: String,
        val foods: List<String>,
        val carbsGrams: Int?,
        val caloriesKcal: Int?,
        val note: String,
        val postMealHours: Int? = null
    )

    private val fastingPresets = listOf(
        MealPreset(
            timing = MealTiming.FASTING,
            hour = 7,
            minute = 15,
            baseGlucose = 96,
            title = "아침 공복 측정",
            foods = listOf("미지근한 물 1잔"),
            carbsGrams = 0,
            caloriesKcal = 0,
            note = "기상 직후 공복 상태, 안정적인 수치 유지"
        ),
        MealPreset(
            timing = MealTiming.FASTING,
            hour = 7,
            minute = 30,
            baseGlucose = 104,
            title = "아침 공복 측정",
            foods = listOf("보리차 1잔"),
            carbsGrams = 0,
            caloriesKcal = 0,
            note = "전날 늦은 저녁 영향으로 공복 혈당 소폭 상승"
        )
    )

    private val breakfastPresets = listOf(
        MealPreset(
            timing = MealTiming.POST_BREAKFAST,
            hour = 9,
            minute = 40,
            baseGlucose = 124,
            title = "단백질 중심 한식 아침",
            foods = listOf("현미밥 1/2공기", "계란찜", "구운 김", "시금치나물", "된장국"),
            carbsGrams = 38,
            caloriesKcal = 410,
            note = "채소와 계란을 먼저 섭취해 식후 혈당 스파이크 억제",
            postMealHours = 2
        ),
        MealPreset(
            timing = MealTiming.POST_BREAKFAST,
            hour = 9,
            minute = 55,
            baseGlucose = 154,
            title = "베이커리 간편 아침",
            foods = listOf("크루아상 1개", "딸기잼", "바닐라 라떼"),
            carbsGrams = 66,
            caloriesKcal = 540,
            note = "당류가 포함된 커피와 정제 탄수화물로 140 mg/dL 초과",
            postMealHours = 1
        ),
        MealPreset(
            timing = MealTiming.POST_BREAKFAST,
            hour = 9,
            minute = 30,
            baseGlucose = 118,
            title = "오트밀 & 요거트 볼",
            foods = listOf("오트밀 40g", "무가당 그릭요거트", "블루베리", "아몬드 10알"),
            carbsGrams = 32,
            caloriesKcal = 350,
            note = "식이섬유가 풍부해 완만하게 유지",
            postMealHours = 2
        )
    )

    private val lunchPresets = listOf(
        MealPreset(
            timing = MealTiming.POST_LUNCH,
            hour = 13,
            minute = 45,
            baseGlucose = 166,
            title = "제육덮밥 점심 외식",
            foods = listOf("제육볶음", "백미밥 1공기", "계란국", "배추김치"),
            carbsGrams = 78,
            caloriesKcal = 690,
            note = "달콤한 양념과 백미 섭취로 식후 1시간 혈당 140 크게 초과",
            postMealHours = 1
        ),
        MealPreset(
            timing = MealTiming.POST_LUNCH,
            hour = 13,
            minute = 30,
            baseGlucose = 128,
            title = "연어 포케 샐러드 볼",
            foods = listOf("생연어 120g", "현미밥 1/3공기", "아보카도", "양상추", "오리엔탈 드레싱"),
            carbsGrams = 34,
            caloriesKcal = 480,
            note = "단백질과 건강한 지방 비율이 높아 식후 혈당 안정",
            postMealHours = 1
        ),
        MealPreset(
            timing = MealTiming.POST_LUNCH,
            hour = 13,
            minute = 50,
            baseGlucose = 151,
            title = "바지락 칼국수",
            foods = listOf("밀가루 칼국수 1인분", "바지락", "애호박", "겉절이 김치"),
            carbsGrams = 82,
            caloriesKcal = 560,
            note = "면 요리 단품 식사로 식후 1시간 140 기준선 초과",
            postMealHours = 1
        ),
        MealPreset(
            timing = MealTiming.POST_LUNCH,
            hour = 13,
            minute = 25,
            baseGlucose = 121,
            title = "닭가슴살 쌈밥 정식",
            foods = listOf("훈제 닭가슴살", "잡곡밥 1/2공기", "상추/깻잎 쌈", "청국장"),
            carbsGrams = 40,
            caloriesKcal = 450,
            note = "쌈 채소와 함께 천천히 20분 이상 식사",
            postMealHours = 2
        )
    )

    private val snackPresets = listOf(
        MealPreset(
            timing = MealTiming.SNACK,
            hour = 16,
            minute = 20,
            baseGlucose = 112,
            title = "오후 저당 간식",
            foods = listOf("구운 아몬드 15알", "아이스 아메리카노"),
            carbsGrams = 5,
            caloriesKcal = 115,
            note = "탄수화물이 거의 없어 혈당 변동 미미",
            postMealHours = 2
        ),
        MealPreset(
            timing = MealTiming.SNACK,
            hour = 16,
            minute = 35,
            baseGlucose = 178,
            title = "분식 오후 간식",
            foods = listOf("쌀떡볶이 1인분", "어묵 2꼬치", "튀김 2조각"),
            carbsGrams = 88,
            caloriesKcal = 620,
            note = "고당질·정제 탄수화물 간식으로 급격한 혈당 상승",
            postMealHours = 1
        ),
        MealPreset(
            timing = MealTiming.SNACK,
            hour = 16,
            minute = 10,
            baseGlucose = 132,
            title = "사과 & 땅콩버터",
            foods = listOf("사과 1/2개", "무가당 땅콩버터 1스푼"),
            carbsGrams = 18,
            caloriesKcal = 170,
            note = "과일에 지방/단백질을 곁들여 흡수 속도 완화",
            postMealHours = 1
        )
    )

    private val dinnerPresets = listOf(
        MealPreset(
            timing = MealTiming.POST_DINNER,
            hour = 20,
            minute = 15,
            baseGlucose = 134,
            title = "고등어구이 집밥 저녁",
            foods = listOf("고등어구이 1토막", "잡곡밥 1/2공기", "콩나물무침", "두부조림", "미역국"),
            carbsGrams = 42,
            caloriesKcal = 520,
            note = "식후 20분 가벼운 산책으로 식후 1시간 140 이하 유지",
            postMealHours = 1
        ),
        MealPreset(
            timing = MealTiming.POST_DINNER,
            hour = 20,
            minute = 30,
            baseGlucose = 172,
            title = "중식 회식 저녁",
            foods = listOf("간짜장", "탕수육 5조각", "단무지"),
            carbsGrams = 95,
            caloriesKcal = 840,
            note = "고탄수+기름진 식단으로 저녁 혈당 140 초과",
            postMealHours = 1
        ),
        MealPreset(
            timing = MealTiming.POST_DINNER,
            hour = 19,
            minute = 55,
            baseGlucose = 123,
            title = "소고기 샤브샤브",
            foods = listOf("소고기 목심 120g", "청경채/배추/버섯", "칼국수 소량"),
            carbsGrams = 28,
            caloriesKcal = 460,
            note = "채소와 고기를 충분히 먼저 먹어 매우 안정적",
            postMealHours = 2
        )
    )

    private val bedtimePresets = listOf(
        MealPreset(
            timing = MealTiming.BEDTIME,
            hour = 22,
            minute = 40,
            baseGlucose = 114,
            title = "취침 전 점검",
            foods = listOf("카모마일 허브티"),
            carbsGrams = 0,
            caloriesKcal = 0,
            note = "저녁 식사 후 3시간 경과, 안정적인 취침 전 혈당"
        ),
        MealPreset(
            timing = MealTiming.BEDTIME,
            hour = 22,
            minute = 50,
            baseGlucose = 143,
            title = "야식 후 취침 전 측정",
            foods = listOf("치킨 3조각", "제로콜라"),
            carbsGrams = 22,
            caloriesKcal = 430,
            note = "취침 전 늦은 섭취로 140 기준선 소폭 상회"
        )
    )

    fun generateDataset(anchorDate: LocalDate = LocalDate.now()): List<GlucoseRecord> {
        val records = mutableListOf<GlucoseRecord>()
        val rng = Random(20261130)

        // 오늘 포함 최근 65일 데이터 생성 (일별/주별/월별 이동 검증 가능)
        for (daysAgo in 64 downTo 0) {
            val date = anchorDate.minusDays(daysAgo.toLong())

            if (daysAgo == 0) {
                // 오늘(기본 일별 화면)은 시연 및 검증을 위해 140 이하 & 초과 케이스가 명확히 섞인 풍부한 타임라인 구성
                val todayEntries = listOf(
                    fastingPresets[0] to 95,
                    breakfastPresets[0] to 126,
                    lunchPresets[0] to 164,
                    snackPresets[0] to 114,
                    dinnerPresets[0] to 135,
                    bedtimePresets[0] to 118
                )
                todayEntries.forEachIndexed { idx, (preset, glucose) ->
                    records.add(buildRecord("today_$idx", date, preset, glucose))
                }
                continue
            }

            if (daysAgo == 1) {
                val yesterdayEntries = listOf(
                    fastingPresets[1] to 103,
                    breakfastPresets[1] to 156,
                    lunchPresets[1] to 129,
                    snackPresets[1] to 176,
                    dinnerPresets[2] to 124
                )
                yesterdayEntries.forEachIndexed { idx, (preset, glucose) ->
                    records.add(buildRecord("yest_$idx", date, preset, glucose))
                }
                continue
            }

            // 나머지 날짜들은 현실적인 패턴으로 4~5회 측정 기록 생성
            val fasting = fastingPresets[rng.nextInt(fastingPresets.size)]
            val breakfast = breakfastPresets[rng.nextInt(breakfastPresets.size)]
            val lunch = lunchPresets[rng.nextInt(lunchPresets.size)]
            val snack = if (rng.nextFloat() < 0.72f) snackPresets[rng.nextInt(snackPresets.size)] else null
            val dinner = dinnerPresets[rng.nextInt(dinnerPresets.size)]
            val bedtime = if (rng.nextFloat() < 0.55f) bedtimePresets[rng.nextInt(bedtimePresets.size)] else null

            listOfNotNull(fasting, breakfast, lunch, snack, dinner, bedtime)
                .forEachIndexed { idx, preset ->
                    val jitter = rng.nextInt(-8, 11)
                    val value = (preset.baseGlucose + jitter).coerceIn(78, 215)
                    records.add(buildRecord("d_${daysAgo}_$idx", date, preset, value))
                }
        }

        return records.sortedBy { it.timestamp }
    }

    private fun buildRecord(
        id: String,
        date: LocalDate,
        preset: MealPreset,
        glucose: Int
    ): GlucoseRecord {
        return GlucoseRecord(
            id = id,
            timestamp = LocalDateTime.of(date, LocalTime.of(preset.hour, preset.minute)),
            glucoseMgDl = glucose,
            timing = preset.timing,
            meal = MealDetail(
                title = preset.title,
                foods = preset.foods,
                carbsGrams = preset.carbsGrams,
                caloriesKcal = preset.caloriesKcal,
                note = preset.note
            ),
            postMealHours = preset.postMealHours
        )
    }
}

