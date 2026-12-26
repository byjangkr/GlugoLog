package com.glucolog.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glucolog.app.data.drive.GlucoseDrivePayloadParser
import com.glucolog.app.model.DEFAULT_FASTING_THRESHOLD
import com.glucolog.app.model.DEFAULT_ONE_HOUR_THRESHOLD
import com.glucolog.app.model.DEFAULT_TWO_HOUR_THRESHOLD
import com.glucolog.app.model.DataSourceMode
import com.glucolog.app.model.DriveSyncConfig
import com.glucolog.app.model.GlucoseRecord
import com.glucolog.app.model.MealTiming
import com.glucolog.app.model.ThresholdConfig
import com.glucolog.app.model.ThresholdViewMode
import com.glucolog.app.ui.theme.GlucoColors
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormatter = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
private val fullDateTimeFormatter = DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E) a h:mm", Locale.KOREAN)

@Composable
fun SelectedMealPreviewCard(
    record: GlucoseRecord,
    thresholdConfig: ThresholdConfig,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    val limit = thresholdConfig.thresholdFor(record)
    val isFasting = record.timing == MealTiming.FASTING
    val isOver = record.isOver(limit)
    val delta = record.deltaFrom(limit)
    val accentColor = when {
        isOver -> GlucoColors.OverRed
        isFasting -> GlucoColors.FastingLine
        else -> GlucoColors.SafeGreen
    }
    val softBg = when {
        isOver -> GlucoColors.OverBg
        isFasting -> GlucoColors.FastingBg
        else -> GlucoColors.SafeBg
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onOpenDetail() },
        shape = RoundedCornerShape(18.dp),
        color = GlucoColors.Surface,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, accentColor.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(softBg),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = record.glucoseMgDl.toString(),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accentColor
                    )
                    Text(
                        text = "mg/dL",
                        fontSize = 9.sp,
                        color = accentColor
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${record.timing.emoji} ${record.timingDisplayLabel}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isFasting) GlucoColors.FastingLine else GlucoColors.TealDark
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "· ${record.timestamp.format(timeFormatter)}",
                        fontSize = 11.5.sp,
                        color = GlucoColors.TextMuted
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = record.meal?.title ?: "기록된 식단 없음",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlucoColors.TextPrimary
                )
                val foodsText = record.meal?.foods?.joinToString(", ").orEmpty()
                if (foodsText.isNotEmpty()) {
                    Text(
                        text = foodsText,
                        fontSize = 12.sp,
                        color = GlucoColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = softBg
            ) {
                Text(
                    text = when {
                        isOver && isFasting -> "공복 +$delta 초과"
                        isOver -> "+$delta 초과"
                        isFasting -> "공복 안정 ›"
                        else -> "상세 ›"
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
        }
    }
}

@Composable
fun GlucoseRecordListItem(
    record: GlucoseRecord,
    thresholdConfig: ThresholdConfig,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val limit = thresholdConfig.thresholdFor(record)
    val isFasting = record.timing == MealTiming.FASTING
    val isOver = record.isOver(limit)
    val delta = record.deltaFrom(limit)
    val statusColor = when {
        isOver -> GlucoColors.OverRed
        isFasting -> GlucoColors.FastingLine
        else -> GlucoColors.SafeGreen
    }
    val badgeBg = when {
        isOver -> GlucoColors.OverBg
        isFasting -> GlucoColors.FastingBg
        else -> GlucoColors.SafeBg
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = GlucoColors.Surface,
        shadowElevation = if (isSelected) 3.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isSelected) {
                        Modifier.border(1.5.dp, GlucoColors.TealPrimary, RoundedCornerShape(16.dp))
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(GlucoColors.SurfaceMuted),
                contentAlignment = Alignment.Center
            ) {
                Text(text = record.timing.emoji, fontSize = 18.sp)
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = record.meal?.title ?: record.timing.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlucoColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${record.timestamp.monthValue}/${record.timestamp.dayOfMonth} ${record.timestamp.format(timeFormatter)} · ${record.timingDisplayLabel}",
                    fontSize = 11.5.sp,
                    color = GlucoColors.TextMuted
                )
                val foods = record.meal?.foods.orEmpty()
                if (foods.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "🍽 ${foods.joinToString(" · ")}",
                        fontSize = 12.sp,
                        color = GlucoColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = "${record.glucoseMgDl} mg/dL",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = when {
                        isFasting && isOver -> "공복 $limit 초과 (+$delta)"
                        isFasting -> "공복 $limit 이하 안정"
                        isOver -> "$limit 초과 (+$delta)"
                        else -> "$limit 이하 안정"
                    },
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusColor
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MealDetailBottomSheet(
    record: GlucoseRecord,
    thresholdConfig: ThresholdConfig,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val limit = thresholdConfig.thresholdFor(record)
    val isFasting = record.timing == MealTiming.FASTING
    val isOver = record.isOver(limit)
    val delta = record.deltaFrom(limit)
    val statusColor = when {
        isOver -> GlucoColors.OverRed
        isFasting -> GlucoColors.FastingLine
        else -> GlucoColors.SafeGreen
    }
    val statusBg = when {
        isOver -> GlucoColors.OverBg
        isFasting -> GlucoColors.FastingBg
        else -> GlucoColors.SafeBg
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GlucoColors.Surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            // Top glucose header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "${record.timing.emoji} ${record.timingDisplayLabel}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlucoColors.TealDark
                    )
                    Text(
                        text = record.timestamp.format(fullDateTimeFormatter),
                        fontSize = 12.sp,
                        color = GlucoColors.TextMuted
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusBg
                ) {
                    Text(
                        text = if (isOver) {
                            "$limit 기준 +$delta 초과"
                        } else {
                            "$limit 기준 ${-delta} 이하 안정"
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = record.glucoseMgDl.toString(),
                    fontSize = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = statusColor
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "mg/dL",
                    modifier = Modifier.padding(bottom = 7.dp),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlucoColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Mini threshold bar (60 .. limit .. 220)
            ThresholdGaugeBar(
                glucose = record.glucoseMgDl,
                thresholdMgDl = limit,
                thresholdLabel = thresholdConfig.thresholdContextLabel(record),
                isFasting = isFasting
            )

            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(color = GlucoColors.BorderLight)
            Spacer(modifier = Modifier.height(16.dp))

            // Food eaten section
            Text(
                text = "🍽 당시 섭취한 음식",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = GlucoColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            val meal = record.meal
            if (meal == null) {
                Text(
                    text = "연결된 식단 기록이 없습니다.",
                    fontSize = 13.sp,
                    color = GlucoColors.TextMuted
                )
            } else {
                Text(
                    text = meal.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlucoColors.TealDark
                )

                Spacer(modifier = Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    meal.foods.forEach { food ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = GlucoColors.SurfaceMuted
                        ) {
                            Text(
                                text = food,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = GlucoColors.TextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NutritionBadgeCard(
                        label = "추정 탄수화물",
                        value = meal.carbsGrams?.let { "${it}g" } ?: "-",
                        modifier = Modifier.weight(1f)
                    )
                    NutritionBadgeCard(
                        label = "열량",
                        value = meal.caloriesKcal?.let { "${it} kcal" } ?: "-",
                        modifier = Modifier.weight(1f)
                    )
                }

                if (meal.note.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = GlucoColors.Background
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "메모",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = GlucoColors.TextMuted
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = meal.note,
                                fontSize = 13.sp,
                                color = GlucoColors.TextSecondary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GlucoColors.TealPrimary)
            ) {
                Text(
                    text = "확인",
                    modifier = Modifier.padding(vertical = 4.dp),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ThresholdGaugeBar(
    glucose: Int,
    thresholdMgDl: Int,
    thresholdLabel: String,
    isFasting: Boolean = false
) {
    val minRange = 60f
    val maxRange = 220f
    val progress = ((glucose - minRange) / (maxRange - minRange)).coerceIn(0.03f, 0.98f)
    val thresholdProgress = ((thresholdMgDl - minRange) / (maxRange - minRange)).coerceIn(0.05f, 0.95f)
    val barColor = when {
        glucose > thresholdMgDl -> GlucoColors.OverRed
        isFasting -> GlucoColors.FastingLine
        else -> GlucoColors.SafeGreen
    }
    val markerColor = if (isFasting) GlucoColors.FastingLine else GlucoColors.ThresholdLine

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(GlucoColors.SurfaceMuted)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(barColor)
            )
            // threshold marker
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.weight(thresholdProgress))
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(10.dp)
                        .background(markerColor)
                )
                Spacer(modifier = Modifier.weight(1f - thresholdProgress))
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "60", fontSize = 10.sp, color = GlucoColors.TextMuted)
            Text(
                text = "$thresholdLabel mg/dL",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = markerColor
            )
            Text(text = "220+", fontSize = 10.sp, color = GlucoColors.TextMuted)
        }
    }
}

@Composable
private fun NutritionBadgeCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = GlucoColors.Background
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = label, fontSize = 11.sp, color = GlucoColors.TextMuted)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = GlucoColors.TextPrimary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveSyncDialog(
    config: DriveSyncConfig,
    isSyncing: Boolean = false,
    statusMessage: String? = null,
    onDismiss: () -> Unit,
    onPickDriveFile: () -> Unit = {},
    onSyncByLink: (fileIdOrUrl: String, accessToken: String, fileName: String) -> Unit = { _, _, _ -> },
    onRefreshNow: () -> Unit = {},
    onSave: (fileName: String, fileId: String) -> Unit,
    onSwitchToMock: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var fileName by remember(config) { mutableStateOf(config.driveFileName) }
    var fileIdOrUrl by remember(config) { mutableStateOf(config.driveFileId) }
    var accessToken by remember { mutableStateOf("") }
    var showTokenField by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GlucoColors.Surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "Google Drive 데이터 연동",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = GlucoColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = GlucoColors.TealContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "현재 상태: ${config.mode.label}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlucoColors.TealDark
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = config.lastSyncedLabel,
                        fontSize = 11.5.sp,
                        color = GlucoColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "지원 형식: 식단·혈당 기록표(.xlsx / Google Sheets) 및 JSON",
                        fontSize = 11.sp,
                        color = GlucoColors.TealDark
                    )
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GlucoColors.OverBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusMessage,
                        modifier = Modifier.padding(10.dp),
                        fontSize = 11.5.sp,
                        color = GlucoColors.OverRedDark
                    )
                }
            }

            if (config.canAutoRefresh) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onRefreshNow,
                    enabled = !isSyncing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = GlucoColors.TealPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("최신 데이터 불러오는 중...")
                    } else {
                        Text("🔄 지금 최신 데이터로 새로고침", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onPickDriveFile,
                enabled = !isSyncing,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GlucoColors.TealPrimary)
            ) {
                Text(
                    text = "📂 Google Drive / 기기에서 기록표(.xlsx) 열기",
                    modifier = Modifier.padding(vertical = 4.dp),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlucoColors.BorderLight)
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "또는 Google Drive 공유 링크 / File ID로 동기화",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = GlucoColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = fileIdOrUrl,
                onValueChange = { fileIdOrUrl = it },
                label = { Text("Drive 공유 링크 또는 File ID") },
                placeholder = { Text("https://drive.google.com/file/d/... 또는 File ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text("표시 파일명") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(onClick = { showTokenField = !showTokenField }) {
                Text(
                    text = if (showTokenField) "OAuth 토큰 입력 숨기기" else "비공개 파일용 OAuth Access Token 입력 (선택)",
                    fontSize = 11.5.sp
                )
            }

            if (showTokenField) {
                OutlinedTextField(
                    value = accessToken,
                    onValueChange = { accessToken = it },
                    label = { Text("OAuth 2.0 Bearer Token (선택)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            OutlinedButton(
                onClick = { onSyncByLink(fileIdOrUrl, accessToken, fileName) },
                enabled = !isSyncing && fileIdOrUrl.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = GlucoColors.TealPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("동기화 중...")
                } else {
                    Text("🔗 링크 / ID로 지금 동기화", fontWeight = FontWeight.SemiBold)
                }
            }

            if (config.mode == DataSourceMode.GOOGLE_DRIVE) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onSwitchToMock,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("가상 데이터(프로토타입)로 전환", fontSize = 12.sp, color = GlucoColors.TextSecondary)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("닫기")
                }
                OutlinedButton(
                    onClick = { onSave(fileName, fileIdOrUrl) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("링크만 저장", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThresholdSettingsBottomSheet(
    config: ThresholdConfig,
    onDismiss: () -> Unit,
    onSave: (oneHourLimit: Int, twoHourLimit: Int, fastingLimit: Int, activeMode: ThresholdViewMode) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var oneHourText by remember(config) { mutableStateOf(config.oneHourLimitMgDl.toString()) }
    var twoHourText by remember(config) { mutableStateOf(config.twoHourLimitMgDl.toString()) }
    var fastingText by remember(config) { mutableStateOf(config.fastingLimitMgDl.toString()) }
    var selectedMode by remember(config) { mutableStateOf(config.activeMode) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = GlucoColors.Surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "혈당 기준치 설정",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = GlucoColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "식후 1시간 뒤·2시간 뒤·공복 기준 수치를 조정하고 그래프에 표시할 기준 모드를 선택하세요.",
                fontSize = 12.sp,
                color = GlucoColors.TextSecondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "화면 적용 기준",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = GlucoColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThresholdViewMode.entries.forEach { mode ->
                    val isSelected = mode == selectedMode
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedMode = mode },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) GlucoColors.TealPrimary else GlucoColors.SurfaceMuted
                    ) {
                        Text(
                            text = mode.label,
                            modifier = Modifier.padding(vertical = 9.dp),
                            textAlign = TextAlign.Center,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.White else GlucoColors.TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            ThresholdValueStepperRow(
                label = "식후 1시간 뒤 기준 (mg/dL)",
                valueText = oneHourText,
                fallback = DEFAULT_ONE_HOUR_THRESHOLD,
                onValueChange = { oneHourText = it }
            )

            Spacer(modifier = Modifier.height(10.dp))

            ThresholdValueStepperRow(
                label = "식후 2시간 뒤 기준 (mg/dL)",
                valueText = twoHourText,
                fallback = DEFAULT_TWO_HOUR_THRESHOLD,
                onValueChange = { twoHourText = it }
            )

            Spacer(modifier = Modifier.height(10.dp))

            ThresholdValueStepperRow(
                label = "공복 기준 (mg/dL)",
                valueText = fastingText,
                fallback = DEFAULT_FASTING_THRESHOLD,
                onValueChange = { fastingText = it }
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = {
                    oneHourText = DEFAULT_ONE_HOUR_THRESHOLD.toString()
                    twoHourText = DEFAULT_TWO_HOUR_THRESHOLD.toString()
                    fastingText = DEFAULT_FASTING_THRESHOLD.toString()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "기본값 복원 (1시간 140 / 2시간 120 / 공복 95)",
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("닫기")
                }
                Button(
                    onClick = {
                        val oneHour = oneHourText.toIntOrNull() ?: config.oneHourLimitMgDl
                        val twoHour = twoHourText.toIntOrNull() ?: config.twoHourLimitMgDl
                        val fasting = fastingText.toIntOrNull() ?: config.fastingLimitMgDl
                        onSave(oneHour, twoHour, fasting, selectedMode)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GlucoColors.TealPrimary)
                ) {
                    Text("적용", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ThresholdValueStepperRow(
    label: String,
    valueText: String,
    fallback: Int,
    onValueChange: (String) -> Unit
) {
    val numeric = valueText.toIntOrNull() ?: fallback
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = valueText,
            onValueChange = { input ->
                if (input.length <= 3 && input.all { it.isDigit() }) {
                    onValueChange(input)
                }
            },
            label = { Text(label, fontSize = 12.sp) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f)
        )

        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { onValueChange((numeric - 5).coerceAtLeast(60).toString()) },
            shape = RoundedCornerShape(10.dp),
            color = GlucoColors.SurfaceMuted
        ) {
            Text(
                text = "-5",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = GlucoColors.TextPrimary
            )
        }

        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { onValueChange((numeric + 5).coerceAtMost(300).toString()) },
            shape = RoundedCornerShape(10.dp),
            color = GlucoColors.SurfaceMuted
        ) {
            Text(
                text = "+5",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = GlucoColors.TextPrimary
            )
        }
    }
}

private val sectionDateFormatter = DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", Locale.KOREAN)

@Composable
fun DateGroupDividerHeader(
    date: java.time.LocalDate,
    dayRecords: List<GlucoseRecord>,
    thresholdConfig: ThresholdConfig,
    modifier: Modifier = Modifier
) {
    val overCount = dayRecords.count { it.isOver(thresholdConfig.thresholdFor(it)) }
    val maxGlucose = dayRecords.maxOfOrNull { it.glucoseMgDl } ?: 0
    val hasOver = overCount > 0
    val accentColor = if (hasOver) GlucoColors.OverRed else GlucoColors.SafeGreen
    val pillBg = if (hasOver) GlucoColors.OverBg else GlucoColors.SafeBg

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp)
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = GlucoColors.BorderLight
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = date.format(sectionDateFormatter),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlucoColors.TextPrimary
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = pillBg
            ) {
                val summaryText = if (hasOver) {
                    "${dayRecords.size}건 · 초과 ${overCount} · 최고 $maxGlucose"
                } else {
                    "${dayRecords.size}건 · 모두 안정 (최고 $maxGlucose)"
                }
                Text(
                    text = summaryText,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor
                )
            }
        }
    }
}
