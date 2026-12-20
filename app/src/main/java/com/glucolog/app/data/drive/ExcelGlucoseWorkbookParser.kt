package com.glucolog.app.data.drive

import com.glucolog.app.model.GlucoseRecord
import com.glucolog.app.model.MealDetail
import com.glucolog.app.model.MealTiming
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure-Kotlin .xlsx parser tailored for the user's Google Drive blood glucose log
 * (e.g. `0-식단_혈당_기록표_20261024-1130.xlsx` with columns: 날짜 | 구분 | 식단 | 혈당 | 비고).
 */
object ExcelGlucoseWorkbookParser {

    private val MONTH_DAY_REGEX = Regex("""(\d{1,2})\.(\d{1,2})""")
    private val FULL_DATE_REGEX = Regex("""(20\d{2})[.\-/](\d{1,2})[.\-/](\d{1,2})""")
    private val YEAR_REGEX = Regex("""(20\d{2})""")
    private val NUMBER_REGEX = Regex("""\b(\d{2,3})\b""")
    private val SLASH_NUMBERS_REGEX = Regex("""\d{2,3}""")

    fun parse(bytes: ByteArray): List<GlucoseRecord> {
        return parse(ByteArrayInputStream(bytes))
    }

    fun parse(inputStream: InputStream): List<GlucoseRecord> {
        val entries = readZipEntries(inputStream)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
        val sheetPath = resolveFirstSheetPath(entries)
        val sheetBytes = entries[sheetPath]
            ?: throw IllegalArgumentException("엑셀 시트 데이터를 찾을 수 없습니다 ($sheetPath).")

        val rawRows = parseSheetRows(sheetBytes, sharedStrings)
        return mapRowsToRecords(rawRows)
    }

    private fun readZipEntries(inputStream: InputStream): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        ZipInputStream(inputStream).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    map[entry.name] = zip.readBytes()
                }
                zip.closeEntry()
            }
        }
        return map
    }

    private fun resolveFirstSheetPath(entries: Map<String, ByteArray>): String {
        val workbookBytes = entries["xl/workbook.xml"]
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]
        if (workbookBytes != null && relsBytes != null) {
            val factory = DocumentBuilderFactory.newInstance()
            val wbDoc = factory.newDocumentBuilder().parse(ByteArrayInputStream(workbookBytes))
            val sheets = wbDoc.getElementsByTagName("sheet")
            if (sheets.length > 0) {
                val firstSheet = sheets.item(0) as? Element
                val rId = firstSheet?.getAttribute("r:id")
                if (!rId.isNullOrBlank()) {
                    val relsDoc = factory.newDocumentBuilder().parse(ByteArrayInputStream(relsBytes))
                    val rels = relsDoc.getElementsByTagName("Relationship")
                    for (i in 0 until rels.length) {
                        val rel = rels.item(i) as? Element ?: continue
                        if (rel.getAttribute("Id") == rId) {
                            val target = rel.getAttribute("Target").trimStart('/')
                            val resolved = if (target.startsWith("xl/")) target else "xl/$target"
                            if (entries.containsKey(resolved)) return resolved
                        }
                    }
                }
            }
        }
        return entries.keys.firstOrNull { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            ?: "xl/worksheets/sheet1.xml"
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val doc = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(ByteArrayInputStream(bytes))
        val siNodes = doc.getElementsByTagName("si")
        val result = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            val si = siNodes.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent ?: "")
            }
            result.add(sb.toString())
        }
        return result
    }

    private fun parseSheetRows(
        sheetBytes: ByteArray,
        sharedStrings: List<String>
    ): List<Map<String, String>> {
        val doc = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(ByteArrayInputStream(sheetBytes))
        val rowNodes = doc.getElementsByTagName("row")
        val rows = ArrayList<Map<String, String>>(rowNodes.length)

        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as? Element ?: continue
            val rowMap = LinkedHashMap<String, String>()
            val children = rowEl.childNodes
            for (j in 0 until children.length) {
                val node = children.item(j)
                if (node.nodeType != Node.ELEMENT_NODE || node.nodeName != "c") continue
                val cell = node as Element
                val ref = cell.getAttribute("r")
                val col = ref.takeWhile { it.isLetter() }.uppercase()
                if (col.isEmpty()) continue

                val type = cell.getAttribute("t")
                val value = extractCellText(cell, type, sharedStrings).trim()
                if (value.isNotEmpty()) {
                    rowMap[col] = value
                }
            }
            if (rowMap.isNotEmpty()) {
                rows.add(rowMap)
            }
        }
        return rows
    }

    private fun extractCellText(
        cell: Element,
        type: String,
        sharedStrings: List<String>
    ): String {
        if (type == "inlineStr") {
            val isNodes = cell.getElementsByTagName("is")
            if (isNodes.length > 0) {
                val isEl = isNodes.item(0) as Element
                val tNodes = isEl.getElementsByTagName("t")
                val sb = StringBuilder()
                for (k in 0 until tNodes.length) {
                    sb.append(tNodes.item(k).textContent ?: "")
                }
                return sb.toString()
            }
        }

        val vNodes = cell.getElementsByTagName("v")
        if (vNodes.length == 0) return ""
        val raw = vNodes.item(0).textContent ?: ""
        return when (type) {
            "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
            else -> raw
        }
    }

    private fun mapRowsToRecords(rows: List<Map<String, String>>): List<GlucoseRecord> {
        var currentYear = detectBaseYear(rows)
        var headerIndex = -1
        var dateCol = "A"
        var timingCol = "B"
        var mealCol = "C"
        var glucoseCol = "D"
        var noteCol = "E"

        for (idx in rows.indices) {
            val row = rows[idx]
            val values = row.values
            if (values.any { it.contains("구분") } && values.any { it.contains("혈당") }) {
                headerIndex = idx
                row.forEach { (col, text) ->
                    when {
                        text.contains("날짜") -> dateCol = col
                        text.contains("구분") -> timingCol = col
                        text.contains("식단") -> mealCol = col
                        text.contains("혈당") -> glucoseCol = col
                        text.contains("비고") -> noteCol = col
                    }
                }
                break
            }
        }

        val startIndex = if (headerIndex >= 0) headerIndex + 1 else 0
        var currentDate: LocalDate? = null
        var dateTagNote = ""
        val records = mutableListOf<GlucoseRecord>()

        for (rowIdx in startIndex until rows.size) {
            val row = rows[rowIdx]
            val rawDate = row[dateCol].orEmpty()
            val rawTiming = row[timingCol].orEmpty()
            val rawMeal = row[mealCol].orEmpty()
            val rawGlucose = row[glucoseCol].orEmpty()
            val rawNote = row[noteCol].orEmpty()

            // Stop or skip legend/footer rows
            if (rawDate.startsWith("■") || rawMeal.startsWith("■")) continue

            if (rawDate.isNotEmpty()) {
                val parsed = parseDateCell(rawDate, currentYear, currentDate)
                if (parsed != null) {
                    currentYear = parsed.year
                    currentDate = parsed
                    dateTagNote = extractDateExtraNote(rawDate)
                }
            }

            val date = currentDate ?: continue
            if (rawGlucose.isEmpty() || rawGlucose == "-" || rawGlucose.equals("x", true) || rawGlucose.contains("측정x")) {
                continue
            }

            // Handle OGTT 2nd test multi-value row: "88 / 202 / 129 / 183"
            if (rawGlucose.contains("/") && rawTiming.contains("임당")) {
                val numbers = SLASH_NUMBERS_REGEX.findAll(rawGlucose).map { it.value.toInt() }.toList()
                val ogttSlots = listOf(
                    Triple(MealTiming.FASTING, LocalTime.of(8, 30), null to "임당 2차 · 공복"),
                    Triple(MealTiming.POST_BREAKFAST, LocalTime.of(9, 30), 1 to "임당 2차 · 1시간"),
                    Triple(MealTiming.POST_BREAKFAST, LocalTime.of(10, 30), 2 to "임당 2차 · 2시간"),
                    Triple(MealTiming.POST_LUNCH, LocalTime.of(11, 30), 1 to "임당 2차 · 3시간")
                )
                numbers.forEachIndexed { i, value ->
                    val slot = ogttSlots.getOrNull(i) ?: return@forEachIndexed
                    records.add(
                        GlucoseRecord(
                            id = "xlsx_${rowIdx}_$i",
                            timestamp = LocalDateTime.of(date, slot.second),
                            glucoseMgDl = value,
                            timing = slot.first,
                            meal = MealDetail(
                                title = slot.third.second,
                                foods = parseFoodItems(rawMeal),
                                note = combineNotes(dateTagNote, rawNote)
                            ),
                            postMealHours = slot.third.first
                        )
                    )
                }
                continue
            }

            val glucoseValue = NUMBER_REGEX.find(rawGlucose)?.groupValues?.get(1)?.toIntOrNull()
                ?: continue

            val (timing, defaultTime) = mapTimingAndDefaultTime(rawTiming)
            val postMealHours = extractPostMealHours(rawTiming, rawGlucose, rawNote)
            val foods = parseFoodItems(rawMeal)
            val cleanNote = buildCleanNote(dateTagNote, rawGlucose, rawNote)

            val mealTitle = when {
                rawTiming.contains("임당") -> rawTiming
                foods.isNotEmpty() -> {
                    val preview = foods.take(2).joinToString(", ")
                    if (foods.size > 2) "$preview 외 ${foods.size - 2}종" else preview
                }
                timing == MealTiming.FASTING -> "공복 측정"
                else -> "${timing.label} 식단"
            }

            records.add(
                GlucoseRecord(
                    id = "xlsx_$rowIdx",
                    timestamp = LocalDateTime.of(date, defaultTime),
                    glucoseMgDl = glucoseValue,
                    timing = timing,
                    meal = MealDetail(
                        title = mealTitle,
                        foods = foods,
                        note = cleanNote
                    ),
                    postMealHours = postMealHours
                )
            )
        }

        return records.sortedBy { it.timestamp }
    }

    private fun detectBaseYear(rows: List<Map<String, String>>): Int {
        for (row in rows.take(5)) {
            for (text in row.values) {
                val match = YEAR_REGEX.find(text)
                if (match != null) {
                    return match.groupValues[1].toInt()
                }
            }
        }
        return LocalDate.now().year
    }

    private fun parseDateCell(
        rawDate: String,
        currentYear: Int,
        previousDate: LocalDate?
    ): LocalDate? {
        val full = FULL_DATE_REGEX.find(rawDate)
        if (full != null) {
            return runCatching {
                LocalDate.of(
                    full.groupValues[1].toInt(),
                    full.groupValues[2].toInt(),
                    full.groupValues[3].toInt()
                )
            }.getOrNull()
        }

        val md = MONTH_DAY_REGEX.find(rawDate)
        if (md != null) {
            val month = md.groupValues[1].toInt()
            val day = md.groupValues[2].toInt()
            val adjustedYear = if (previousDate != null && previousDate.monthValue == 12 && month == 1) {
                currentYear + 1
            } else {
                currentYear
            }
            return runCatching { LocalDate.of(adjustedYear, month, day) }.getOrNull()
        }

        // Excel serial date fallback (days since 1899-12-30)
        val serial = rawDate.toDoubleOrNull()?.toLong()
        if (serial != null && serial in 30000L..80000L) {
            return LocalDate.of(1899, 12, 30).plusDays(serial)
        }
        return null
    }

    private fun extractDateExtraNote(rawDate: String): String {
        val lines = rawDate.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size <= 1) return ""
        return lines.drop(1).joinToString(" ")
    }

    private fun mapTimingAndDefaultTime(rawTiming: String): Pair<MealTiming, LocalTime> {
        return when {
            rawTiming.contains("공복") -> MealTiming.FASTING to LocalTime.of(7, 30)
            rawTiming.contains("아침") -> MealTiming.POST_BREAKFAST to LocalTime.of(9, 30)
            rawTiming.contains("점심") -> MealTiming.POST_LUNCH to LocalTime.of(13, 30)
            rawTiming.contains("간식") -> MealTiming.SNACK to LocalTime.of(16, 0)
            rawTiming.contains("저녁") -> MealTiming.POST_DINNER to LocalTime.of(19, 30)
            rawTiming.contains("취침") -> MealTiming.BEDTIME to LocalTime.of(22, 30)
            rawTiming.contains("임당") -> MealTiming.POST_BREAKFAST to LocalTime.of(10, 0)
            else -> MealTiming.POST_LUNCH to LocalTime.of(12, 0)
        }
    }

    private fun extractPostMealHours(
        rawTiming: String,
        rawGlucose: String,
        rawNote: String
    ): Int? {
        if (rawTiming.contains("공복")) return null
        val combined = "$rawGlucose $rawNote".lowercase()
        return when {
            combined.contains("1h") || combined.contains("1시간") -> 1
            combined.contains("2h") || combined.contains("2시간") || combined.contains("2.5h") || combined.contains("2.5시간") -> 2
            else -> null
        }
    }

    private fun parseFoodItems(rawMeal: String): List<String> {
        if (rawMeal.isBlank() || rawMeal.trim() == "-") return emptyList()
        return rawMeal
            .replace("\n", ",")
            .replace(">", ",")
            .replace("·", ",")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "-" }
    }

    private fun buildCleanNote(dateTag: String, rawGlucose: String, rawNote: String): String {
        val noteParts = mutableListOf<String>()
        if (dateTag.isNotBlank()) noteParts.add(dateTag)
        if (rawGlucose.contains("2.5h")) noteParts.add("식후 2.5시간 측정")
        val trimmedNote = rawNote.trim()
        if (trimmedNote.isNotEmpty() && trimmedNote != "1h" && trimmedNote != "2h") {
            noteParts.add(trimmedNote)
        }
        return noteParts.distinct().joinToString(" · ")
    }

    private fun combineNotes(a: String, b: String): String {
        return listOf(a.trim(), b.trim()).filter { it.isNotEmpty() }.distinct().joinToString(" · ")
    }
}

