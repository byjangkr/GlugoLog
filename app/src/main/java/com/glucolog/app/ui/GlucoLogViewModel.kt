package com.glucolog.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.glucolog.app.data.drive.GlucoseRepository
import com.glucolog.app.data.drive.HybridGlucoseRepository
import com.glucolog.app.data.settings.InMemoryThresholdSettingsStore
import com.glucolog.app.data.settings.ThresholdSettingsStore
import com.glucolog.app.model.DriveSyncConfig
import com.glucolog.app.model.GlucoseRecord
import com.glucolog.app.model.PeriodSummary
import com.glucolog.app.model.ThresholdConfig
import com.glucolog.app.model.ThresholdViewMode
import com.glucolog.app.model.ViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

data class GlucoUiState(
    val isLoading: Boolean = true,
    val viewMode: ViewMode = ViewMode.DAILY,
    val anchorDate: LocalDate = LocalDate.now(),
    val rangeStartDate: LocalDate = LocalDate.now().minusDays(6),
    val rangeEndDate: LocalDate = LocalDate.now(),
    val selectedDayInPeriod: LocalDate = LocalDate.now(),
    val allRecords: List<GlucoseRecord> = emptyList(),
    val periodRecords: List<GlucoseRecord> = emptyList(),
    val focusedRecordsForList: List<GlucoseRecord> = emptyList(),
    val selectedRecord: GlucoseRecord? = null,
    val showMealDetailSheet: Boolean = false,
    val showDriveDialog: Boolean = false,
    val isDriveSyncing: Boolean = false,
    val isAutoRefreshing: Boolean = false,
    val driveStatusMessage: String? = null,
    val showThresholdDialog: Boolean = false,
    val thresholdConfig: ThresholdConfig = ThresholdConfig(),
    val driveSyncConfig: DriveSyncConfig = DriveSyncConfig(),
    val periodTitle: String = "",
    val summary: PeriodSummary? = null,
    val errorMessage: String? = null
)

class GlucoLogViewModel(
    private val repository: GlucoseRepository = HybridGlucoseRepository(),
    private val thresholdStore: ThresholdSettingsStore = InMemoryThresholdSettingsStore()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        GlucoUiState(thresholdConfig = thresholdStore.load())
    )
    val uiState: StateFlow<GlucoUiState> = _uiState.asStateFlow()

    private val dayFormatter = DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", Locale.KOREAN)
    private val shortDayFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
    private val monthFormatter = DateTimeFormatter.ofPattern("yyyy년 M월", Locale.KOREAN)
    private val rangeDateFormatter = DateTimeFormatter.ofPattern("yyyy.M.d", Locale.KOREAN)
    private var lastAutoRefreshElapsedMs: Long = 0L

    init {
        loadData()
    }

    fun loadData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.loadRecords()
                .onSuccess { records ->
                    _uiState.update { current ->
                        val initialAnchor = resolveInitialAnchor(current.anchorDate, records)
                        val minDate = records.minOfOrNull { it.timestamp.toLocalDate() } ?: initialAnchor
                        val maxDate = records.maxOfOrNull { it.timestamp.toLocalDate() } ?: initialAnchor
                        val defaultStart = maxOfDate(minDate, maxDate.minusDays(6))
                        recomputePeriodState(
                            current.copy(
                                isLoading = false,
                                anchorDate = initialAnchor,
                                rangeStartDate = defaultStart,
                                rangeEndDate = maxDate,
                                selectedDayInPeriod = initialAnchor,
                                allRecords = records,
                                driveSyncConfig = repository.getDriveSyncConfig()
                            )
                        )
                    }
                    if (repository.getDriveSyncConfig().canAutoRefresh) {
                        refreshDriveData(silent = true, force = true)
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "데이터를 불러오지 못했습니다."
                        )
                    }
                }
        }
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.update { current ->
            val updated = current.copy(
                viewMode = mode,
                selectedDayInPeriod = if (mode == ViewMode.CUSTOM_RANGE) current.rangeEndDate else current.anchorDate,
                showMealDetailSheet = false
            )
            recomputePeriodState(updated)
        }
    }

    fun setCustomDateRange(start: LocalDate, end: LocalDate) {
        val (orderedStart, orderedEnd) = if (start.isAfter(end)) end to start else start to end
        _uiState.update { current ->
            recomputePeriodState(
                current.copy(
                    viewMode = ViewMode.CUSTOM_RANGE,
                    rangeStartDate = orderedStart,
                    rangeEndDate = orderedEnd,
                    selectedDayInPeriod = orderedEnd,
                    showMealDetailSheet = false
                )
            )
        }
    }

    fun applyQuickRangeDays(daysInclusive: Int) {
        _uiState.update { current ->
            val maxDate = current.allRecords.maxOfOrNull { it.timestamp.toLocalDate() } ?: LocalDate.now()
            val minDate = current.allRecords.minOfOrNull { it.timestamp.toLocalDate() } ?: maxDate
            val start = if (daysInclusive <= 0) {
                minDate
            } else {
                maxOfDate(minDate, maxDate.minusDays((daysInclusive - 1).toLong()))
            }
            recomputePeriodState(
                current.copy(
                    viewMode = ViewMode.CUSTOM_RANGE,
                    rangeStartDate = start,
                    rangeEndDate = maxDate,
                    selectedDayInPeriod = maxDate,
                    showMealDetailSheet = false
                )
            )
        }
    }

    fun setThresholdMode(mode: ThresholdViewMode) {
        _uiState.update { current ->
            val updatedConfig = current.thresholdConfig.copy(activeMode = mode)
            thresholdStore.save(updatedConfig)
            recomputePeriodState(current.copy(thresholdConfig = updatedConfig))
        }
    }

    fun openThresholdDialog() {
        _uiState.update { it.copy(showThresholdDialog = true) }
    }

    fun dismissThresholdDialog() {
        _uiState.update { it.copy(showThresholdDialog = false) }
    }

    fun saveThresholdSettings(
        oneHourLimit: Int,
        twoHourLimit: Int,
        fastingLimit: Int,
        activeMode: ThresholdViewMode
    ) {
        val sanitized = ThresholdConfig(
            oneHourLimitMgDl = oneHourLimit.coerceIn(70, 300),
            twoHourLimitMgDl = twoHourLimit.coerceIn(70, 300),
            fastingLimitMgDl = fastingLimit.coerceIn(60, 250),
            activeMode = activeMode
        )
        thresholdStore.save(sanitized)
        _uiState.update { current ->
            recomputePeriodState(
                current.copy(
                    thresholdConfig = sanitized,
                    showThresholdDialog = false
                )
            )
        }
    }

    fun navigatePeriod(step: Int) {
        _uiState.update { current ->
            val newAnchor = when (current.viewMode) {
                ViewMode.DAILY -> current.anchorDate.plusDays(step.toLong())
                ViewMode.WEEKLY -> current.anchorDate.plusWeeks(step.toLong())
                ViewMode.MONTHLY -> current.anchorDate.plusMonths(step.toLong())
                ViewMode.CUSTOM_RANGE -> current.anchorDate
            }
            recomputePeriodState(
                current.copy(
                    anchorDate = newAnchor,
                    selectedDayInPeriod = newAnchor,
                    showMealDetailSheet = false
                )
            )
        }
    }

    fun jumpToToday() {
        _uiState.update { current ->
            val today = LocalDate.now()
            val target = if (current.allRecords.any { it.timestamp.toLocalDate() == today }) {
                today
            } else {
                current.allRecords.maxOfOrNull { it.timestamp.toLocalDate() } ?: today
            }
            recomputePeriodState(
                current.copy(
                    anchorDate = target,
                    selectedDayInPeriod = target,
                    showMealDetailSheet = false
                )
            )
        }
    }

    fun selectRecord(record: GlucoseRecord, openSheet: Boolean = true) {
        _uiState.update { current ->
            val recordDate = record.timestamp.toLocalDate()
            val updatedList = when (current.viewMode) {
                ViewMode.DAILY -> current.periodRecords
                ViewMode.WEEKLY, ViewMode.MONTHLY ->
                    current.periodRecords.filter { it.timestamp.toLocalDate() == recordDate }
                ViewMode.CUSTOM_RANGE -> current.focusedRecordsForList.ifEmpty { current.periodRecords }
            }
            current.copy(
                selectedDayInPeriod = recordDate,
                focusedRecordsForList = updatedList.ifEmpty { current.periodRecords },
                selectedRecord = record,
                showMealDetailSheet = openSheet
            )
        }
    }

    fun selectDayInPeriod(date: LocalDate) {
        _uiState.update { current ->
            val dayRecords = current.periodRecords.filter { it.timestamp.toLocalDate() == date }
            val highlight = dayRecords.maxByOrNull { it.glucoseMgDl } ?: dayRecords.firstOrNull()
            current.copy(
                selectedDayInPeriod = date,
                focusedRecordsForList = dayRecords,
                selectedRecord = highlight ?: current.selectedRecord,
                showMealDetailSheet = false
            )
        }
    }

    fun showAllPeriodRecords() {
        _uiState.update { current ->
            current.copy(focusedRecordsForList = current.periodRecords)
        }
    }

    fun dismissMealDetailSheet() {
        _uiState.update { it.copy(showMealDetailSheet = false) }
    }

    fun openDriveDialog() {
        _uiState.update { it.copy(showDriveDialog = true, driveStatusMessage = null) }
    }

    fun dismissDriveDialog() {
        _uiState.update { it.copy(showDriveDialog = false, driveStatusMessage = null) }
    }

    fun saveDriveConfig(fileName: String, fileId: String) {
        repository.updateDriveConfig(fileName, fileId)
        _uiState.update {
            it.copy(
                driveSyncConfig = repository.getDriveSyncConfig(),
                showDriveDialog = false
            )
        }
    }

    fun importWorkbookFromPicker(
        fileName: String,
        bytes: ByteArray,
        documentUri: String = ""
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isDriveSyncing = true, driveStatusMessage = null) }
            repository.importWorkbookBytes(fileName, bytes, documentUri)
                .onSuccess { records ->
                    lastAutoRefreshElapsedMs = System.currentTimeMillis()
                    _uiState.update { current ->
                        val latestDate = records.maxOfOrNull { it.timestamp.toLocalDate() } ?: current.anchorDate
                        val earliestDate = records.minOfOrNull { it.timestamp.toLocalDate() } ?: latestDate
                        recomputePeriodState(
                            current.copy(
                                isDriveSyncing = false,
                                showDriveDialog = false,
                                driveStatusMessage = null,
                                anchorDate = latestDate,
                                rangeStartDate = maxOfDate(earliestDate, latestDate.minusDays(6)),
                                rangeEndDate = latestDate,
                                selectedDayInPeriod = latestDate,
                                allRecords = records,
                                driveSyncConfig = repository.getDriveSyncConfig()
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isDriveSyncing = false,
                            driveStatusMessage = err.message ?: "엑셀 파일을 읽는 중 오류가 발생했습니다."
                        )
                    }
                }
        }
    }

    fun refreshDriveData(silent: Boolean = false, force: Boolean = false) {
        val currentState = _uiState.value
        if (!currentState.driveSyncConfig.canAutoRefresh) return
        if (currentState.isAutoRefreshing || currentState.isDriveSyncing) return

        val now = System.currentTimeMillis()
        if (!force && silent && (now - lastAutoRefreshElapsedMs) < 15_000L) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAutoRefreshing = true,
                    driveStatusMessage = if (silent) it.driveStatusMessage else null
                )
            }
            repository.refreshActiveDriveSource()
                .onSuccess { records ->
                    lastAutoRefreshElapsedMs = System.currentTimeMillis()
                    _uiState.update { current ->
                        val prevLatest = current.allRecords.maxOfOrNull { it.timestamp.toLocalDate() }
                        val newLatest = records.maxOfOrNull { it.timestamp.toLocalDate() } ?: current.anchorDate
                        val updatedAnchor = if (prevLatest != null && current.anchorDate == prevLatest && newLatest.isAfter(prevLatest)) {
                            newLatest
                        } else {
                            current.anchorDate
                        }
                        val updatedRangeEnd = if (prevLatest != null && current.rangeEndDate == prevLatest && newLatest.isAfter(prevLatest)) {
                            newLatest
                        } else {
                            current.rangeEndDate
                        }
                        recomputePeriodState(
                            current.copy(
                                isAutoRefreshing = false,
                                anchorDate = updatedAnchor,
                                rangeEndDate = updatedRangeEnd,
                                selectedDayInPeriod = if (updatedAnchor != current.anchorDate) updatedAnchor else current.selectedDayInPeriod,
                                allRecords = records,
                                driveSyncConfig = repository.getDriveSyncConfig()
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isAutoRefreshing = false,
                            driveStatusMessage = if (silent) {
                                it.driveStatusMessage
                            } else {
                                err.message ?: "최신 데이터를 불러오지 못했습니다."
                            }
                        )
                    }
                }
        }
    }

    fun syncFromGoogleDriveLink(fileIdOrUrl: String, accessToken: String, fileName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isDriveSyncing = true, driveStatusMessage = null) }
            repository.syncFromGoogleDrive(fileIdOrUrl, accessToken, fileName)
                .onSuccess { records ->
                    _uiState.update { current ->
                        val latestDate = records.maxOfOrNull { it.timestamp.toLocalDate() } ?: current.anchorDate
                        val earliestDate = records.minOfOrNull { it.timestamp.toLocalDate() } ?: latestDate
                        recomputePeriodState(
                            current.copy(
                                isDriveSyncing = false,
                                showDriveDialog = false,
                                driveStatusMessage = null,
                                anchorDate = latestDate,
                                rangeStartDate = maxOfDate(earliestDate, latestDate.minusDays(6)),
                                rangeEndDate = latestDate,
                                selectedDayInPeriod = latestDate,
                                allRecords = records,
                                driveSyncConfig = repository.getDriveSyncConfig()
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isDriveSyncing = false,
                            driveStatusMessage = err.message ?: "Google Drive 동기화에 실패했습니다."
                        )
                    }
                }
        }
    }

    fun switchToMockPreview() {
        viewModelScope.launch {
            _uiState.update { it.copy(isDriveSyncing = true, driveStatusMessage = null) }
            repository.switchToMockPreview()
                .onSuccess { records ->
                    val today = LocalDate.now()
                    val earliest = records.minOfOrNull { it.timestamp.toLocalDate() } ?: today
                    _uiState.update { current ->
                        recomputePeriodState(
                            current.copy(
                                isDriveSyncing = false,
                                showDriveDialog = false,
                                anchorDate = today,
                                rangeStartDate = maxOfDate(earliest, today.minusDays(6)),
                                rangeEndDate = today,
                                selectedDayInPeriod = today,
                                allRecords = records,
                                driveSyncConfig = repository.getDriveSyncConfig()
                            )
                        )
                    }
                }
        }
    }

    private fun maxOfDate(a: LocalDate, b: LocalDate): LocalDate = if (a.isAfter(b)) a else b

    private fun resolveInitialAnchor(currentAnchor: LocalDate, records: List<GlucoseRecord>): LocalDate {
        if (records.isEmpty()) return currentAnchor
        val hasCurrent = records.any { it.timestamp.toLocalDate() == currentAnchor }
        return if (hasCurrent) currentAnchor else records.maxOf { it.timestamp.toLocalDate() }
    }

    private fun recomputePeriodState(state: GlucoUiState): GlucoUiState {
        val anchor = state.anchorDate
        val (filtered, title) = when (state.viewMode) {
            ViewMode.DAILY -> {
                val list = state.allRecords.filter { it.timestamp.toLocalDate() == anchor }
                list to anchor.format(dayFormatter)
            }
            ViewMode.WEEKLY -> {
                val weekStart = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val weekEnd = weekStart.plusDays(6)
                val list = state.allRecords.filter {
                    val d = it.timestamp.toLocalDate()
                    !d.isBefore(weekStart) && !d.isAfter(weekEnd)
                }
                val label = "${weekStart.format(shortDayFormatter)} ~ ${weekEnd.format(shortDayFormatter)}"
                list to label
            }
            ViewMode.MONTHLY -> {
                val ym = YearMonth.from(anchor)
                val list = state.allRecords.filter {
                    YearMonth.from(it.timestamp.toLocalDate()) == ym
                }
                list to anchor.format(monthFormatter)
            }
            ViewMode.CUSTOM_RANGE -> {
                val start = state.rangeStartDate
                val end = state.rangeEndDate
                val list = state.allRecords.filter {
                    val d = it.timestamp.toLocalDate()
                    !d.isBefore(start) && !d.isAfter(end)
                }
                val label = "${start.format(rangeDateFormatter)} ~ ${end.format(rangeDateFormatter)}"
                list to label
            }
        }

        val focusedDay = if (state.viewMode == ViewMode.DAILY) {
            anchor
        } else {
            val hasAnchorDay = filtered.any { it.timestamp.toLocalDate() == state.selectedDayInPeriod }
            if (hasAnchorDay) state.selectedDayInPeriod
            else filtered.lastOrNull()?.timestamp?.toLocalDate() ?: anchor
        }

        val focusedList = when (state.viewMode) {
            ViewMode.DAILY, ViewMode.CUSTOM_RANGE -> filtered
            ViewMode.WEEKLY, ViewMode.MONTHLY -> {
                val dayItems = filtered.filter { it.timestamp.toLocalDate() == focusedDay }
                dayItems.ifEmpty { filtered }
            }
        }

        val defaultSelected = focusedList.maxByOrNull { it.glucoseMgDl }
            ?: filtered.maxByOrNull { it.glucoseMgDl }

        val cfg = state.thresholdConfig
        val summary = if (filtered.isNotEmpty()) {
            val avg = filtered.map { it.glucoseMgDl }.average().roundToInt()
            val min = filtered.minOf { it.glucoseMgDl }
            val max = filtered.maxOf { it.glucoseMgDl }
            val overCount = filtered.count { it.isOver(cfg.thresholdFor(it)) }
            val withinRate = (((filtered.size - overCount).toDouble() / filtered.size) * 100.0).roundToInt()
            val label = when (cfg.activeMode) {
                ThresholdViewMode.ONE_HOUR -> "${cfg.oneHourLimitMgDl} 이하 안정"
                ThresholdViewMode.TWO_HOUR -> "${cfg.twoHourLimitMgDl} 이하 안정"
                ThresholdViewMode.BY_TIMING -> "시점별 기준 안정"
            }
            PeriodSummary(
                average = avg,
                min = min,
                max = max,
                totalCount = filtered.size,
                overThresholdCount = overCount,
                withinThresholdRatePercent = withinRate,
                thresholdLabel = label
            )
        } else {
            null
        }

        return state.copy(
            periodRecords = filtered,
            selectedDayInPeriod = focusedDay,
            focusedRecordsForList = focusedList,
            selectedRecord = defaultSelected,
            periodTitle = title,
            summary = summary
        )
    }

    class Factory(
        private val repository: GlucoseRepository,
        private val thresholdStore: ThresholdSettingsStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GlucoLogViewModel(
                repository = repository,
                thresholdStore = thresholdStore
            ) as T
        }
    }
}
