package com.glucolog.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glucolog.app.model.GlucoseRecord
import com.glucolog.app.model.MealTiming
import com.glucolog.app.model.ThresholdConfig
import com.glucolog.app.model.ThresholdViewMode
import com.glucolog.app.model.ViewMode
import com.glucolog.app.ui.theme.GlucoColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private data class ChartBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val minY: Float,
    val maxY: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)

    fun yForValue(glucose: Float): Float {
        val ratio = ((glucose - minY) / (maxY - minY)).coerceIn(0f, 1f)
        return bottom - ratio * height
    }
}

private data class TappablePoint(
    val center: Offset,
    val record: GlucoseRecord
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlucoseChartCard(
    viewMode: ViewMode,
    anchorDate: LocalDate,
    rangeStartDate: LocalDate = anchorDate,
    rangeEndDate: LocalDate = anchorDate,
    records: List<GlucoseRecord>,
    selectedRecord: GlucoseRecord?,
    selectedDayInPeriod: LocalDate,
    thresholdConfig: ThresholdConfig,
    onPointClick: (GlucoseRecord) -> Unit,
    onDaySelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryLine = thresholdConfig.chartPrimaryLineMgDl()
    val secondaryLine = thresholdConfig.chartSecondaryLineMgDl()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = GlucoColors.Surface,
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = when (viewMode) {
                            ViewMode.DAILY -> "시간대별 혈당 추이"
                            ViewMode.WEEKLY -> "주간 혈당 분포 (월~일)"
                            ViewMode.MONTHLY -> "월간 혈당 추이 (일별 최고·평균)"
                            ViewMode.CUSTOM_RANGE -> "기간별 혈당 추이 (일별 최고·평균)"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlucoColors.TextPrimary
                    )
                    Text(
                        text = "수치 점을 누르면 당시 먹은 음식 정보를 볼 수 있어요",
                        fontSize = 11.5.sp,
                        color = GlucoColors.TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Legend row (wrapped cleanly with FlowRow)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val safeLegend = if (thresholdConfig.activeMode == ThresholdViewMode.BY_TIMING) {
                    "시점 기준 안정"
                } else {
                    "$primaryLine 이하 안정"
                }
                val overLegend = if (thresholdConfig.activeMode == ThresholdViewMode.BY_TIMING) {
                    "기준 초과"
                } else {
                    "$primaryLine 초과"
                }
                LegendDot(color = GlucoColors.SafeGreen, label = safeLegend)
                LegendDot(color = GlucoColors.OverRed, label = overLegend)
                LegendDash(
                    color = GlucoColors.ThresholdLine,
                    label = if (secondaryLine != null) {
                        "1시간 $primaryLine"
                    } else {
                        "기준선 $primaryLine mg/dL"
                    }
                )
                if (secondaryLine != null) {
                    LegendDash(
                        color = GlucoColors.ThresholdTwoHourLine,
                        label = "2시간 $secondaryLine"
                    )
                }
                LegendDash(
                    color = GlucoColors.FastingLine,
                    label = "공복 기준 ${thresholdConfig.fastingLimitMgDl} (◆)"
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (records.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlucoColors.Background),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "이 기간에 기록된 혈당 데이터가 없습니다.",
                        fontSize = 13.sp,
                        color = GlucoColors.TextMuted
                    )
                }
            } else {
                when (viewMode) {
                    ViewMode.DAILY -> DailyGlucoseCanvasChart(
                        records = records,
                        selectedRecord = selectedRecord,
                        thresholdConfig = thresholdConfig,
                        onPointClick = onPointClick
                    )

                    ViewMode.WEEKLY -> WeeklyGlucoseCanvasChart(
                        anchorDate = anchorDate,
                        records = records,
                        selectedRecord = selectedRecord,
                        selectedDay = selectedDayInPeriod,
                        thresholdConfig = thresholdConfig,
                        onPointClick = onPointClick,
                        onDaySelect = onDaySelect
                    )

                    ViewMode.MONTHLY -> {
                        val ym = YearMonth.from(anchorDate)
                        val monthDays = remember(ym) { (1..ym.lengthOfMonth()).map { ym.atDay(it) } }
                        MultiDayRangeCanvasChart(
                            days = monthDays,
                            records = records,
                            selectedDay = selectedDayInPeriod,
                            thresholdConfig = thresholdConfig,
                            xAxisLabelForIndex = { idx, day, total ->
                                val d = day.dayOfMonth
                                if (d == 1 || d % 5 == 0 || idx == total - 1) "${d}일" else null
                            },
                            onDaySelect = onDaySelect,
                            onPointClick = onPointClick
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        MonthlyCalendarHeatmap(
                            anchorDate = anchorDate,
                            records = records,
                            selectedDay = selectedDayInPeriod,
                            thresholdConfig = thresholdConfig,
                            onDaySelect = onDaySelect
                        )
                    }

                    ViewMode.CUSTOM_RANGE -> {
                        val rangeDays = remember(rangeStartDate, rangeEndDate) {
                            buildList {
                                var d = rangeStartDate
                                while (!d.isAfter(rangeEndDate)) {
                                    add(d)
                                    d = d.plusDays(1)
                                }
                            }
                        }
                        val labelStep = max(1, rangeDays.size / 5)
                        MultiDayRangeCanvasChart(
                            days = rangeDays,
                            records = records,
                            selectedDay = selectedDayInPeriod,
                            thresholdConfig = thresholdConfig,
                            xAxisLabelForIndex = { idx, day, total ->
                                if (idx == 0 || idx == total - 1 || idx % labelStep == 0) {
                                    "${day.monthValue}/${day.dayOfMonth}"
                                } else null
                            },
                            onDaySelect = onDaySelect,
                            onPointClick = onPointClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = label, fontSize = 11.sp, color = GlucoColors.TextSecondary)
    }
}

@Composable
private fun LegendDash(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(12.dp)
                .height(2.5.dp)
                .background(color, RoundedCornerShape(2.dp))
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun DailyGlucoseCanvasChart(
    records: List<GlucoseRecord>,
    selectedRecord: GlucoseRecord?,
    thresholdConfig: ThresholdConfig,
    onPointClick: (GlucoseRecord) -> Unit
) {
    val maxData = max(records.maxOfOrNull { it.glucoseMgDl } ?: 180, thresholdConfig.chartPrimaryLineMgDl() + 20)
    val minData = minOf(records.minOfOrNull { it.glucoseMgDl } ?: 80, thresholdConfig.chartSecondaryLineMgDl() ?: 80)
    val maxY = max(210, ((maxData + 20) / 20) * 20).toFloat()
    val minY = minOf(60, ((minData - 15) / 20) * 20).toFloat()

    val sorted = remember(records) { records.sortedBy { it.timestamp } }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(245.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(sorted) {
                    detectTapGestures { tap ->
                        val bounds = createChartBounds(size.width.toFloat(), size.height.toFloat(), minY, maxY)
                        val points = computeDailyPoints(sorted, bounds)
                        val nearest = points.minByOrNull { hypot(it.center.x - tap.x, it.center.y - tap.y) }
                        if (nearest != null && hypot(nearest.center.x - tap.x, nearest.center.y - tap.y) <= 44.dp.toPx()) {
                            onPointClick(nearest.record)
                        }
                    }
                }
        ) {
            val bounds = createChartBounds(size.width, size.height, minY, maxY)
            drawThresholdBackdropAndGrid(bounds, thresholdConfig)

            // X-axis labels: 00시 ~ 24시
            val xLabelPaint = axisLabelPaint(density)
            listOf(0, 6, 12, 18, 24).forEach { hour ->
                val x = bounds.left + (hour / 24f) * bounds.width
                drawLine(
                    color = GlucoColors.BorderLight.copy(alpha = 0.55f),
                    start = Offset(x, bounds.top),
                    end = Offset(x, bounds.bottom),
                    strokeWidth = 1.dp.toPx()
                )
                drawContext.canvas.nativeCanvas.drawText(
                    String.format("%02d시", hour),
                    x,
                    bounds.bottom + 17.dp.toPx(),
                    xLabelPaint
                )
            }

            val points = computeDailyPoints(sorted, bounds)

            // Connecting line path
            if (points.size >= 2) {
                val path = Path().apply {
                    moveTo(points.first().center.x, points.first().center.y)
                    for (i in 1 until points.size) {
                        lineTo(points[i].center.x, points[i].center.y)
                    }
                }
                drawPath(
                    path = path,
                    color = GlucoColors.TealPrimary.copy(alpha = 0.7f),
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            // Draw nodes & value badges
            val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 11.sp.toPx()
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            points.forEach { pt ->
                val isFasting = pt.record.timing == MealTiming.FASTING
                val isOver = pt.record.isOver(thresholdConfig.thresholdFor(pt.record))
                val isSelected = selectedRecord?.id == pt.record.id
                val dotColor = when {
                    isOver -> GlucoColors.OverRed
                    isFasting -> GlucoColors.FastingLine
                    else -> GlucoColors.SafeGreen
                }

                if (isSelected) {
                    drawLine(
                        color = dotColor.copy(alpha = 0.35f),
                        start = Offset(pt.center.x, bounds.top),
                        end = Offset(pt.center.x, bounds.bottom),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                    )
                    drawCircle(
                        color = dotColor.copy(alpha = 0.22f),
                        radius = 15.dp.toPx(),
                        center = pt.center
                    )
                }

                if (isFasting) {
                    drawDiamondMarker(
                        center = pt.center,
                        outerRadius = if (isSelected) 9.5.dp.toPx() else 7.5.dp.toPx(),
                        innerRadius = if (isSelected) 7.dp.toPx() else 5.2.dp.toPx(),
                        color = dotColor
                    )
                } else {
                    drawCircle(
                        color = Color.White,
                        radius = if (isSelected) 8.5.dp.toPx() else 6.5.dp.toPx(),
                        center = pt.center
                    )
                    drawCircle(
                        color = dotColor,
                        radius = if (isSelected) 6.5.dp.toPx() else 4.8.dp.toPx(),
                        center = pt.center
                    )
                }

                valuePaint.color = dotColor.toArgb()
                val labelY = if (pt.center.y - 14.dp.toPx() > bounds.top + 8.dp.toPx()) {
                    pt.center.y - 11.dp.toPx()
                } else {
                    pt.center.y + 18.dp.toPx()
                }
                drawContext.canvas.nativeCanvas.drawText(
                    pt.record.glucoseMgDl.toString(),
                    pt.center.x,
                    labelY,
                    valuePaint
                )
            }
        }
    }
}

@Composable
private fun WeeklyGlucoseCanvasChart(
    anchorDate: LocalDate,
    records: List<GlucoseRecord>,
    selectedRecord: GlucoseRecord?,
    selectedDay: LocalDate,
    thresholdConfig: ThresholdConfig,
    onPointClick: (GlucoseRecord) -> Unit,
    onDaySelect: (LocalDate) -> Unit
) {
    val weekStart = remember(anchorDate) {
        anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val weekDays = remember(weekStart) { (0..6).map { weekStart.plusDays(it.toLong()) } }
    val dayNames = listOf("월", "화", "수", "목", "금", "토", "일")

    val maxData = max(records.maxOfOrNull { it.glucoseMgDl } ?: 180, thresholdConfig.chartPrimaryLineMgDl() + 20)
    val minData = minOf(records.minOfOrNull { it.glucoseMgDl } ?: 80, thresholdConfig.chartSecondaryLineMgDl() ?: 80)
    val maxY = max(210, ((maxData + 20) / 20) * 20).toFloat()
    val minY = minOf(60, ((minData - 15) / 20) * 20).toFloat()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(weekDays, records) {
                    detectTapGestures { tap ->
                        val bounds = createChartBounds(size.width.toFloat(), size.height.toFloat(), minY, maxY)
                        val points = computeWeeklyPoints(weekDays, records, bounds)
                        val nearest = points.minByOrNull { hypot(it.center.x - tap.x, it.center.y - tap.y) }
                        if (nearest != null && hypot(nearest.center.x - tap.x, nearest.center.y - tap.y) <= 32.dp.toPx()) {
                            onPointClick(nearest.record)
                        } else if (tap.x in bounds.left..bounds.right) {
                            val colW = bounds.width / 7f
                            val colIdx = ((tap.x - bounds.left) / colW).toInt().coerceIn(0, 6)
                            onDaySelect(weekDays[colIdx])
                        }
                    }
                }
        ) {
            val bounds = createChartBounds(size.width, size.height, minY, maxY)
            drawThresholdBackdropAndGrid(bounds, thresholdConfig)

            val colW = bounds.width / 7f
            val xLabelPaint = axisLabelPaint(density)
            val subLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 9.5.sp.toPx()
                color = GlucoColors.TextMuted.toArgb()
            }

            // Highlight selected day column & draw day labels
            weekDays.forEachIndexed { idx, day ->
                val cx = bounds.left + colW * (idx + 0.5f)
                if (day == selectedDay) {
                    drawRoundRect(
                        color = GlucoColors.TealPrimary.copy(alpha = 0.08f),
                        topLeft = Offset(bounds.left + colW * idx + 3.dp.toPx(), bounds.top),
                        size = Size(colW - 6.dp.toPx(), bounds.height),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                    )
                }

                xLabelPaint.color = if (day == selectedDay) GlucoColors.TealDark.toArgb() else GlucoColors.TextSecondary.toArgb()
                drawContext.canvas.nativeCanvas.drawText(
                    dayNames[idx],
                    cx,
                    bounds.bottom + 15.dp.toPx(),
                    xLabelPaint
                )
                drawContext.canvas.nativeCanvas.drawText(
                    "${day.monthValue}/${day.dayOfMonth}",
                    cx,
                    bounds.bottom + 27.dp.toPx(),
                    subLabelPaint
                )
            }

            // Daily average trend line & min-max range bar
            val avgOffsets = mutableListOf<Offset>()
            weekDays.forEachIndexed { idx, day ->
                val dayRecords = records.filter { it.timestamp.toLocalDate() == day }
                if (dayRecords.isNotEmpty()) {
                    val cx = bounds.left + colW * (idx + 0.5f)
                    val minVal = dayRecords.minOf { it.glucoseMgDl }.toFloat()
                    val maxVal = dayRecords.maxOf { it.glucoseMgDl }.toFloat()
                    val avgVal = dayRecords.map { it.glucoseMgDl }.average().toFloat()

                    val yTop = bounds.yForValue(maxVal)
                    val yBot = bounds.yForValue(minVal)
                    drawLine(
                        color = GlucoColors.BorderLight,
                        start = Offset(cx, yTop),
                        end = Offset(cx, yBot),
                        strokeWidth = 6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    avgOffsets.add(Offset(cx, bounds.yForValue(avgVal)))
                }
            }

            if (avgOffsets.size >= 2) {
                val avgPath = Path().apply {
                    moveTo(avgOffsets.first().x, avgOffsets.first().y)
                    for (i in 1 until avgOffsets.size) {
                        lineTo(avgOffsets[i].x, avgOffsets[i].y)
                    }
                }
                drawPath(
                    path = avgPath,
                    color = GlucoColors.OceanAccent.copy(alpha = 0.55f),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                        cap = StrokeCap.Round
                    )
                )
            }

            // Individual check dots
            val points = computeWeeklyPoints(weekDays, records, bounds)
            points.forEach { pt ->
                val isFasting = pt.record.timing == MealTiming.FASTING
                val isOver = pt.record.isOver(thresholdConfig.thresholdFor(pt.record))
                val isSelected = selectedRecord?.id == pt.record.id
                val color = when {
                    isOver -> GlucoColors.OverRed
                    isFasting -> GlucoColors.FastingLine
                    else -> GlucoColors.SafeGreen
                }

                if (isSelected) {
                    drawCircle(
                        color = color.copy(alpha = 0.25f),
                        radius = 12.dp.toPx(),
                        center = pt.center
                    )
                }
                if (isFasting) {
                    drawDiamondMarker(
                        center = pt.center,
                        outerRadius = if (isSelected) 8.dp.toPx() else 6.2.dp.toPx(),
                        innerRadius = if (isSelected) 5.8.dp.toPx() else 4.5.dp.toPx(),
                        color = color
                    )
                } else {
                    drawCircle(
                        color = Color.White,
                        radius = if (isSelected) 7.dp.toPx() else 5.5.dp.toPx(),
                        center = pt.center
                    )
                    drawCircle(
                        color = color,
                        radius = if (isSelected) 5.2.dp.toPx() else 4.dp.toPx(),
                        center = pt.center
                    )
                }
            }
        }
    }
}

@Composable
private fun MultiDayRangeCanvasChart(
    days: List<LocalDate>,
    records: List<GlucoseRecord>,
    selectedDay: LocalDate,
    thresholdConfig: ThresholdConfig,
    xAxisLabelForIndex: (index: Int, date: LocalDate, total: Int) -> String?,
    onDaySelect: (LocalDate) -> Unit,
    onPointClick: (GlucoseRecord) -> Unit
) {
    if (days.isEmpty()) return
    val totalDays = days.size

    val maxData = max(records.maxOfOrNull { it.glucoseMgDl } ?: 180, thresholdConfig.chartPrimaryLineMgDl() + 20)
    val minData = minOf(records.minOfOrNull { it.glucoseMgDl } ?: 80, thresholdConfig.chartSecondaryLineMgDl() ?: 80)
    val maxY = max(210, ((maxData + 20) / 20) * 20).toFloat()
    val minY = minOf(60, ((minData - 15) / 20) * 20).toFloat()

    val groupedByDay = remember(records, days) {
        records.groupBy { it.timestamp.toLocalDate() }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(225.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(days, groupedByDay) {
                    detectTapGestures { tap ->
                        val bounds = createChartBounds(size.width.toFloat(), size.height.toFloat(), minY, maxY)
                        if (tap.x in bounds.left..bounds.right) {
                            val stepW = bounds.width / totalDays.toFloat()
                            val idx = ((tap.x - bounds.left) / stepW).toInt().coerceIn(0, totalDays - 1)
                            val tappedDate = days[idx]
                            val dayRecords = groupedByDay[tappedDate]
                            if (!dayRecords.isNullOrEmpty()) {
                                val peak = dayRecords.maxByOrNull { it.glucoseMgDl }!!
                                val peakCenter = Offset(
                                    bounds.left + (idx + 0.5f) * stepW,
                                    bounds.yForValue(peak.glucoseMgDl.toFloat())
                                )
                                if (hypot(peakCenter.x - tap.x, peakCenter.y - tap.y) <= 28.dp.toPx()) {
                                    onPointClick(peak)
                                } else {
                                    onDaySelect(tappedDate)
                                }
                            } else {
                                onDaySelect(tappedDate)
                            }
                        }
                    }
                }
        ) {
            val bounds = createChartBounds(size.width, size.height, minY, maxY)
            drawThresholdBackdropAndGrid(bounds, thresholdConfig)

            val stepW = bounds.width / totalDays.toFloat()
            val xLabelPaint = axisLabelPaint(density)

            days.forEachIndexed { idx, date ->
                val label = xAxisLabelForIndex(idx, date, totalDays)
                if (label != null) {
                    val cx = bounds.left + (idx + 0.5f) * stepW
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        cx,
                        bounds.bottom + 17.dp.toPx(),
                        xLabelPaint
                    )
                }
            }

            // Average trend path across days
            val avgPoints = mutableListOf<Offset>()
            days.forEachIndexed { idx, date ->
                val dayList = groupedByDay[date].orEmpty()
                if (dayList.isNotEmpty()) {
                    val cx = bounds.left + (idx + 0.5f) * stepW
                    val avg = dayList.map { it.glucoseMgDl }.average().toFloat()
                    avgPoints.add(Offset(cx, bounds.yForValue(avg)))
                }
            }

            if (avgPoints.size >= 2) {
                val path = Path().apply {
                    moveTo(avgPoints.first().x, avgPoints.first().y)
                    for (i in 1 until avgPoints.size) {
                        lineTo(avgPoints[i].x, avgPoints[i].y)
                    }
                }
                drawPath(
                    path = path,
                    color = GlucoColors.OceanAccent.copy(alpha = 0.55f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Daily min-max stems & peak dots
            days.forEachIndexed { idx, date ->
                val dayList = groupedByDay[date].orEmpty()
                if (dayList.isEmpty()) return@forEachIndexed

                val cx = bounds.left + (idx + 0.5f) * stepW
                val maxVal = dayList.maxOf { it.glucoseMgDl }
                val minVal = dayList.minOf { it.glucoseMgDl }
                val isOver = dayList.any { it.isOver(thresholdConfig.thresholdFor(it)) }
                val isSelected = date == selectedDay
                val color = if (isOver) GlucoColors.OverRed else GlucoColors.SafeGreen

                if (isSelected) {
                    drawLine(
                        color = GlucoColors.TealPrimary.copy(alpha = 0.3f),
                        start = Offset(cx, bounds.top),
                        end = Offset(cx, bounds.bottom),
                        strokeWidth = 8.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                drawLine(
                    color = color.copy(alpha = 0.38f),
                    start = Offset(cx, bounds.yForValue(maxVal.toFloat())),
                    end = Offset(cx, bounds.yForValue(minVal.toFloat())),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val peakCenter = Offset(cx, bounds.yForValue(maxVal.toFloat()))
                if (isSelected) {
                    drawCircle(
                        color = color.copy(alpha = 0.25f),
                        radius = 9.dp.toPx(),
                        center = peakCenter
                    )
                }
                drawCircle(
                    color = Color.White,
                    radius = if (isSelected) 5.5.dp.toPx() else 4.2.dp.toPx(),
                    center = peakCenter
                )
                drawCircle(
                    color = color,
                    radius = if (isSelected) 4.2.dp.toPx() else 3.2.dp.toPx(),
                    center = peakCenter
                )
            }
        }
    }
}

@Composable
private fun MonthlyCalendarHeatmap(
    anchorDate: LocalDate,
    records: List<GlucoseRecord>,
    selectedDay: LocalDate,
    thresholdConfig: ThresholdConfig,
    onDaySelect: (LocalDate) -> Unit
) {
    val yearMonth = YearMonth.from(anchorDate)
    val firstDayOfMonth = yearMonth.atDay(1)
    // Monday=1 .. Sunday=7 -> offset 0..6
    val leadingBlanks = firstDayOfMonth.dayOfWeek.value - 1
    val totalDays = yearMonth.lengthOfMonth()
    val grouped = remember(records, yearMonth) {
        records.groupBy { it.timestamp.toLocalDate() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(GlucoColors.Background)
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val heatmapTitle = when (thresholdConfig.activeMode) {
                ThresholdViewMode.ONE_HOUR -> "월간 일별 ${thresholdConfig.oneHourLimitMgDl} 기준 달성 현황"
                ThresholdViewMode.TWO_HOUR -> "월간 일별 ${thresholdConfig.twoHourLimitMgDl} 기준 달성 현황"
                ThresholdViewMode.BY_TIMING -> "월간 일별 시점별 기준 달성 현황"
            }
            Text(
                text = heatmapTitle,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlucoColors.TextSecondary
            )
            Text(
                text = "날짜 탭하여 식단 보기",
                fontSize = 11.sp,
                color = GlucoColors.TextMuted
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("월", "화", "수", "목", "금", "토", "일").forEach { d ->
                Text(
                    text = d,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = GlucoColors.TextMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        val totalCells = leadingBlanks + totalDays
        val rows = (totalCells + 6) / 7
        for (r in 0 until rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
            ) {
                for (c in 0 until 7) {
                    val cellIndex = r * 7 + c
                    val dayNum = cellIndex - leadingBlanks + 1
                    if (dayNum < 1 || dayNum > totalDays) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        val date = yearMonth.atDay(dayNum)
                        val dayList = grouped[date].orEmpty()
                        val hasOver = dayList.any { it.isOver(thresholdConfig.thresholdFor(it)) }
                        val isSelected = date == selectedDay
                        val bg = when {
                            dayList.isEmpty() -> Color.Transparent
                            hasOver -> GlucoColors.OverBg
                            else -> GlucoColors.SafeBg
                        }
                        val dotColor = when {
                            dayList.isEmpty() -> Color.Transparent
                            hasOver -> GlucoColors.OverRed
                            else -> GlucoColors.SafeGreen
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(2.dp)
                                .height(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(bg)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(
                                            1.5.dp,
                                            GlucoColors.TealPrimary,
                                            RoundedCornerShape(8.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onDaySelect(date) },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = dayNum.toString(),
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (dayList.isEmpty()) GlucoColors.TextMuted else GlucoColors.TextPrimary
                                )
                                if (dayList.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(4.5.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Density.createChartBounds(
    width: Float,
    height: Float,
    minY: Float,
    maxY: Float
): ChartBounds {
    return ChartBounds(
        left = 38.dp.toPx(),
        top = 18.dp.toPx(),
        right = width - 12.dp.toPx(),
        bottom = height - 34.dp.toPx(),
        minY = minY,
        maxY = maxY
    )
}

private fun DrawScope.drawThresholdBackdropAndGrid(
    bounds: ChartBounds,
    thresholdConfig: ThresholdConfig
) {
    val primaryThreshold = thresholdConfig.chartPrimaryLineMgDl()
    val secondaryThreshold = thresholdConfig.chartSecondaryLineMgDl()
    val fastingThreshold = thresholdConfig.chartFastingLineMgDl()
    val thresholdY = bounds.yForValue(primaryThreshold.toFloat())

    // Shaded zone above primary threshold (danger) & below (safe)
    if (thresholdY > bounds.top) {
        drawRect(
            color = GlucoColors.OverRed.copy(alpha = 0.06f),
            topLeft = Offset(bounds.left, bounds.top),
            size = Size(bounds.width, thresholdY - bounds.top)
        )
    }
    if (bounds.bottom > thresholdY) {
        drawRect(
            color = GlucoColors.SafeGreen.copy(alpha = 0.05f),
            topLeft = Offset(bounds.left, thresholdY),
            size = Size(bounds.width, bounds.bottom - thresholdY)
        )
    }

    val yLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = 10.sp.toPx()
        color = GlucoColors.TextMuted.toArgb()
    }

    val gridStep = 40
    var tick = ((bounds.minY / gridStep).roundToInt()) * gridStep
    while (tick <= bounds.maxY.toInt()) {
        val y = bounds.yForValue(tick.toFloat())
        val nearPrimary = kotlin.math.abs(tick - primaryThreshold) < 12
        val nearSecondary = secondaryThreshold != null && kotlin.math.abs(tick - secondaryThreshold) < 12
        val nearFasting = kotlin.math.abs(tick - fastingThreshold) < 12
        if (!nearPrimary && !nearSecondary && !nearFasting) {
            drawLine(
                color = GlucoColors.BorderLight,
                start = Offset(bounds.left, y),
                end = Offset(bounds.right, y),
                strokeWidth = 1.dp.toPx()
            )
            drawContext.canvas.nativeCanvas.drawText(
                tick.toString(),
                bounds.left - 6.dp.toPx(),
                y + 3.5.dp.toPx(),
                yLabelPaint
            )
        }
        tick += gridStep
    }

    // Secondary threshold line (2-hour target in BY_TIMING mode)
    if (secondaryThreshold != null) {
        val secondaryY = bounds.yForValue(secondaryThreshold.toFloat())
        drawLine(
            color = GlucoColors.ThresholdTwoHourLine,
            start = Offset(bounds.left, secondaryY),
            end = Offset(bounds.right, secondaryY),
            strokeWidth = 1.8.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
        )
        val secAxisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.RIGHT
            textSize = 10.sp.toPx()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = GlucoColors.ThresholdTwoHourLine.toArgb()
        }
        drawContext.canvas.nativeCanvas.drawText(
            secondaryThreshold.toString(),
            bounds.left - 6.dp.toPx(),
            secondaryY + 3.5.dp.toPx(),
            secAxisPaint
        )
        val secBadgeW = 64.dp.toPx()
        val secBadgeH = 15.dp.toPx()
        drawRoundRect(
            color = GlucoColors.ThresholdTwoHourLine,
            topLeft = Offset(bounds.right - secBadgeW - 4.dp.toPx(), secondaryY + 3.dp.toPx()),
            size = Size(secBadgeW, secBadgeH),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
        )
        val secBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 9.sp.toPx()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = android.graphics.Color.WHITE
        }
        drawContext.canvas.nativeCanvas.drawText(
            "2시간 $secondaryThreshold",
            bounds.right - secBadgeW / 2f - 4.dp.toPx(),
            secondaryY + 13.5.dp.toPx(),
            secBadgeTextPaint
        )
    }

    // Distinct fasting baseline (default 95 mg/dL) in ocean blue
    val fastingY = bounds.yForValue(fastingThreshold.toFloat())
    drawLine(
        color = GlucoColors.FastingLine,
        start = Offset(bounds.left, fastingY),
        end = Offset(bounds.right, fastingY),
        strokeWidth = 1.6.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
    )
    val fastingAxisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = 10.sp.toPx()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = GlucoColors.FastingLine.toArgb()
    }
    drawContext.canvas.nativeCanvas.drawText(
        fastingThreshold.toString(),
        bounds.left - 6.dp.toPx(),
        fastingY + 3.5.dp.toPx(),
        fastingAxisPaint
    )
    val fastBadgeW = 54.dp.toPx()
    val fastBadgeH = 15.dp.toPx()
    drawRoundRect(
        color = GlucoColors.FastingLine,
        topLeft = Offset(bounds.left + 4.dp.toPx(), fastingY - fastBadgeH - 3.dp.toPx()),
        size = Size(fastBadgeW, fastBadgeH),
        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
    )
    val fastBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 9.sp.toPx()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = android.graphics.Color.WHITE
    }
    drawContext.canvas.nativeCanvas.drawText(
        "공복 $fastingThreshold",
        bounds.left + 4.dp.toPx() + fastBadgeW / 2f,
        fastingY - 7.dp.toPx(),
        fastBadgeTextPaint
    )

    // Prominent primary threshold dashed line
    drawLine(
        color = GlucoColors.ThresholdLine,
        start = Offset(bounds.left, thresholdY),
        end = Offset(bounds.right, thresholdY),
        strokeWidth = 2.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
    )

    val thresholdAxisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = 10.5.sp.toPx()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = GlucoColors.ThresholdLine.toArgb()
    }
    drawContext.canvas.nativeCanvas.drawText(
        primaryThreshold.toString(),
        bounds.left - 6.dp.toPx(),
        thresholdY + 3.5.dp.toPx(),
        thresholdAxisPaint
    )

    val badgeLabel = if (secondaryThreshold != null) "1시간 $primaryThreshold" else "기준 $primaryThreshold"
    val badgeW = 62.dp.toPx()
    val badgeH = 16.dp.toPx()
    drawRoundRect(
        color = GlucoColors.ThresholdLine,
        topLeft = Offset(bounds.right - badgeW - 4.dp.toPx(), thresholdY - badgeH - 3.dp.toPx()),
        size = Size(badgeW, badgeH),
        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
    )
    val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 9.5.sp.toPx()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = android.graphics.Color.WHITE
    }
    drawContext.canvas.nativeCanvas.drawText(
        badgeLabel,
        bounds.right - badgeW / 2f - 4.dp.toPx(),
        thresholdY - 7.5.dp.toPx(),
        badgeTextPaint
    )
}

private fun DrawScope.drawDiamondMarker(
    center: Offset,
    outerRadius: Float,
    innerRadius: Float,
    color: Color
) {
    val outer = Path().apply {
        moveTo(center.x, center.y - outerRadius)
        lineTo(center.x + outerRadius, center.y)
        lineTo(center.x, center.y + outerRadius)
        lineTo(center.x - outerRadius, center.y)
        close()
    }
    val inner = Path().apply {
        moveTo(center.x, center.y - innerRadius)
        lineTo(center.x + innerRadius, center.y)
        lineTo(center.x, center.y + innerRadius)
        lineTo(center.x - innerRadius, center.y)
        close()
    }
    drawPath(path = outer, color = Color.White)
    drawPath(path = inner, color = color)
}

private fun DrawScope.axisLabelPaint(density: Float): Paint {
    return Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 10.sp.toPx()
        color = GlucoColors.TextSecondary.toArgb()
    }
}

private fun computeDailyPoints(
    sortedRecords: List<GlucoseRecord>,
    bounds: ChartBounds
): List<TappablePoint> {
    return sortedRecords.map { rec ->
        val minuteOfDay = rec.timestamp.hour * 60 + rec.timestamp.minute
        val x = bounds.left + (minuteOfDay / 1440f) * bounds.width
        val y = bounds.yForValue(rec.glucoseMgDl.toFloat())
        TappablePoint(Offset(x, y), rec)
    }
}

private fun computeWeeklyPoints(
    weekDays: List<LocalDate>,
    records: List<GlucoseRecord>,
    bounds: ChartBounds
): List<TappablePoint> {
    val colW = bounds.width / 7f
    val result = mutableListOf<TappablePoint>()
    weekDays.forEachIndexed { idx, day ->
        val dayRecords = records.filter { it.timestamp.toLocalDate() == day }.sortedBy { it.timestamp }
        val centerX = bounds.left + colW * (idx + 0.5f)
        val count = dayRecords.size
        dayRecords.forEachIndexed { rIdx, rec ->
            val spread = if (count <= 1) 0f else {
                val frac = (rIdx.toFloat() / (count - 1)) - 0.5f
                frac * (colW * 0.45f)
            }
            val y = bounds.yForValue(rec.glucoseMgDl.toFloat())
            result.add(TappablePoint(Offset(centerX + spread, y), rec))
        }
    }
    return result
}

