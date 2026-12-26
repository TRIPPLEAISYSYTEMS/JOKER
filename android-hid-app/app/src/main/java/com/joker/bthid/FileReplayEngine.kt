package com.joker.bthid

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream
import kotlin.math.min

/**
 * 100% on-phone parser for Excel (.xlsx), CSV (.csv), and text/PowerShell scripts
 * (.ps1, .bat, .txt, .bas). Zero external libraries and zero server dependency.
 */
object FileReplayEngine {

    const val MAX_ROWS = 250
    const val MAX_COLS = 26
    private const val MAX_FILE_BYTES = 15 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 200
    private const val MAX_ZIP_ENTRY_BYTES = 10 * 1024 * 1024
    private const val MAX_ZIP_TOTAL_BYTES = 30 * 1024 * 1024

    val SAMPLE_EXCEL: ParsedFile = ParsedFile(
        fileName = "Sample_Q4_Orders.xlsx",
        sourceType = "excel",
        sheets = mapOf(
            "Orders" to listOf(
                listOf("Order ID", "Region", "Product", "Qty", "Unit Price", "Total"),
                listOf("ORD-1041", "North", "Desk Dock", "4", "129.00", "=D2*E2"),
                listOf("ORD-1042", "South", "Wireless Keypad", "12", "48.50", "=D3*E3"),
                listOf("ORD-1043", "East", "Ergonomic Mouse", "8", "64.00", "=D4*E4"),
                listOf("ORD-1044", "West", "USB-C Hub", "6", "52.25", "=D5*E5"),
                listOf("ORD-1045", "Midwest", "Laptop Stand", "5", "79.00", "=D6*E6")
            )
        ),
        sheetOrder = listOf("Orders"),
        truncated = false,
        totalSourceRows = 6
    )

    val SAMPLE_PS: ParsedFile = ParsedFile(
        fileName = "terminal_pulse.ps1",
        sourceType = "script",
        sheets = mapOf(
            "Lines" to listOf(
                listOf("# Pure Terminal Synthetic Pulse (Zero PII / No Files)"),
                listOf("Get-Date -Format \"yyyy-MM-dd HH:mm:ss\""),
                listOf("1..3 | ForEach-Object { Write-Host \"[CHECK #\$_] latency=\$(Get-Random -Min 5 -Max 38)ms\" }"),
                listOf("[PSCustomObject]@{ ok = \$true; batch = (Get-Random -Min 10 -Max 99) } | ConvertTo-Json -Compress"),
                listOf("(2..40 | Where-Object { \$n = \$_; -not (2..6 | Where-Object { \$n -ne \$_ -and \$n % \$_ -eq 0 }) }) -join ', '"),
                listOf("Write-Host \"Pulse complete.\" -ForegroundColor Green")
            )
        ),
        sheetOrder = listOf("Lines"),
        truncated = false,
        totalSourceRows = 6
    )

    data class ParsedFile(
        val fileName: String,
        val sourceType: String, // "excel" or "script"
        val sheets: Map<String, List<List<String>>>,
        val sheetOrder: List<String>,
        val truncated: Boolean,
        val totalSourceRows: Int
    ) {
        fun firstSheetName(): String = sheetOrder.firstOrNull() ?: "Sheet1"
        fun rowsFor(sheetName: String): List<List<String>> = sheets[sheetName] ?: emptyList()
    }

    fun countChars(rows: List<List<String>>): Int {
        var total = 0
        for (row in rows) {
            for (cell in row) {
                total += cell.length
            }
        }
        return total
    }

    fun estimateSeconds(rows: List<List<String>>, wpm: Int, @Suppress("UNUSED_PARAMETER") typos: Boolean = false): Int {
        val safeWpm = wpm.coerceIn(18, 120)
        val msPerChar = 60000.0 / (safeWpm * 5.0)
        val chars = countChars(rows)
        val cells = rows.sumOf { it.size }
        val totalMs = chars * msPerChar + cells * 260.0
        return maxOf(1, (totalMs / 1000.0).toInt())
    }

    fun resolveDisplayName(resolver: ContentResolver, uri: Uri): String {
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "uploaded_file"
    }

    private fun readBytesBounded(input: InputStream, maxBytes: Int, label: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("$label exceeds the maximum allowed size (${maxBytes / (1024 * 1024)} MB).")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun normalizeZipTargetPath(rawTarget: String): String? {
        val cleaned = rawTarget.replace('\\', '/')
        val combined = when {
            cleaned.startsWith("/") -> cleaned.trimStart('/')
            cleaned.startsWith("xl/") -> cleaned
            else -> "xl/$cleaned"
        }
        val resolved = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (resolved.isNotEmpty()) resolved.removeLast() else return null
                else -> resolved.addLast(segment)
            }
        }
        val path = resolved.joinToString("/")
        if (path.isEmpty() || !path.startsWith("xl/")) return null
        return path
    }

    fun parseUri(resolver: ContentResolver, uri: Uri): ParsedFile {
        val name = resolveDisplayName(resolver, uri)
        val ext = name.substringAfterLast('.', "").lowercase()
        val bytes = resolver.openInputStream(uri)?.use {
            readBytesBounded(it, MAX_FILE_BYTES, "Selected file")
        } ?: throw IllegalStateException("Could not open selected file.")

        return when (ext) {
            "xlsx", "xlsm" -> parseXlsx(bytes, name)
            "csv" -> parseCsv(String(bytes, StandardCharsets.UTF_8), name)
            "xls" -> throw IllegalArgumentException("Legacy binary .xls isn't supported on-phone yet. Save as .xlsx or .csv and upload again.")
            else -> parseScriptLines(String(bytes, StandardCharsets.UTF_8), name)
        }
    }

    private fun parseScriptLines(rawText: String, fileName: String): ParsedFile {
        val clean = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val allLines = clean.split('\n').toMutableList()
        while (allLines.isNotEmpty() && allLines.last().isEmpty()) {
            allLines.removeAt(allLines.lastIndex)
        }
        val total = allLines.size
        val trimmed = allLines.take(MAX_ROWS).map { listOf(it) }.ifEmpty { listOf(listOf("")) }
        return ParsedFile(
            fileName = fileName,
            sourceType = "script",
            sheets = mapOf("Lines" to trimmed),
            sheetOrder = listOf("Lines"),
            truncated = total > MAX_ROWS,
            totalSourceRows = total
        )
    }

    private fun parseCsv(rawText: String, fileName: String): ParsedFile {
        val clean = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val parsedRows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < clean.length) {
            val ch = clean[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < clean.length && clean[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        parsedRows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            parsedRows.add(currentRow.toList())
        }

        val (normalized, total, truncated) = normalizeRows(parsedRows)
        return ParsedFile(
            fileName = fileName,
            sourceType = "excel",
            sheets = mapOf("Sheet1" to normalized),
            sheetOrder = listOf("Sheet1"),
            truncated = truncated,
            totalSourceRows = total
        )
    }

    private fun parseXlsx(bytes: ByteArray, fileName: String): ParsedFile {
        val entries = HashMap<String, ByteArray>()
        var entryCount = 0
        var totalUncompressed = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        throw IllegalArgumentException("Workbook contains too many internal files (limit: $MAX_ZIP_ENTRIES).")
                    }
                    val remaining = (MAX_ZIP_TOTAL_BYTES - totalUncompressed).coerceAtLeast(0L)
                    val limit = min(MAX_ZIP_ENTRY_BYTES.toLong(), remaining).toInt()
                    val data = readBytesBounded(zis, limit, "Workbook content")
                    totalUncompressed += data.size
                    val key = entry.name.replace('\\', '/').trimStart('/')
                    entries[key] = data
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()

        // Map relationship ID -> target worksheet path
        val relTargets = HashMap<String, String>()
        entries["xl/_rels/workbook.xml.rels"]?.let { relBytes ->
            val p = newParser(relBytes)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name.substringAfter(':') == "Relationship") {
                    val id = p.getAttributeValue(null, "Id") ?: ""
                    val target = p.getAttributeValue(null, "Target") ?: ""
                    if (id.isNotEmpty() && target.isNotEmpty()) {
                        val normalized = normalizeZipTargetPath(target)
                        if (normalized != null) {
                            relTargets[id] = normalized
                        }
                    }
                }
                ev = p.next()
            }
        }

        // Read sheet names & paths from workbook.xml
        val sheetEntries = mutableListOf<Pair<String, String>>()
        entries["xl/workbook.xml"]?.let { wbBytes ->
            val p = newParser(wbBytes)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name.substringAfter(':') == "sheet") {
                    val name = p.getAttributeValue(null, "name") ?: "Sheet${sheetEntries.size + 1}"
                    val rId = p.getAttributeValue(null, "r:id")
                        ?: p.getAttributeValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                        ?: ""
                    val path = relTargets[rId]
                    if (path != null && entries.containsKey(path)) {
                        sheetEntries.add(name to path)
                    }
                }
                ev = p.next()
            }
        }

        // Fallback if workbook relationships were unusual
        if (sheetEntries.isEmpty()) {
            val wsKeys = entries.keys
                .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
                .sorted()
            wsKeys.forEachIndexed { idx, path ->
                sheetEntries.add("Sheet${idx + 1}" to path)
            }
        }

        if (sheetEntries.isEmpty()) {
            throw IllegalArgumentException("No worksheets found inside $fileName.")
        }

        val parsedSheets = LinkedHashMap<String, List<List<String>>>()
        var anyTruncated = false
        var maxSourceRows = 0

        for ((sheetName, path) in sheetEntries) {
            val wsBytes = entries[path] ?: continue
            val rawRows = parseWorksheetXml(wsBytes, sharedStrings)
            val (normalized, total, truncated) = normalizeRows(rawRows)
            parsedSheets[sheetName] = normalized
            if (truncated) anyTruncated = true
            if (total > maxSourceRows) maxSourceRows = total
        }

        return ParsedFile(
            fileName = fileName,
            sourceType = "excel",
            sheets = parsedSheets,
            sheetOrder = parsedSheets.keys.toList(),
            truncated = anyTruncated,
            totalSourceRows = maxSourceRows
        )
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val p = newParser(xmlBytes)
        var inSi = false
        var inT = false
        val current = StringBuilder()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val tag = p.name.substringAfter(':')
                    if (tag == "si") {
                        inSi = true
                        current.setLength(0)
                    } else if (inSi && tag == "t") {
                        inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT) current.append(p.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    if (tag == "t") {
                        inT = false
                    } else if (tag == "si") {
                        list.add(current.toString())
                        inSi = false
                    }
                }
            }
            ev = p.next()
        }
        return list
    }

    private fun parseWorksheetXml(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rowsMap = LinkedHashMap<Int, MutableMap<Int, String>>()
        val p = newParser(xmlBytes)

        var currentRowIdx = 0
        var nextColIdx = 0
        var currentColIdx = 0
        var cellType = ""
        var inCell = false
        var inV = false
        var inT = false
        var inF = false
        val vBuf = StringBuilder()
        val tBuf = StringBuilder()
        val fBuf = StringBuilder()

        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "row" -> {
                            val rAttr = p.getAttributeValue(null, "r")?.toIntOrNull()
                            currentRowIdx = rAttr ?: (currentRowIdx + 1)
                            nextColIdx = 0
                        }
                        "c" -> {
                            inCell = true
                            val ref = p.getAttributeValue(null, "r")
                            currentColIdx = if (!ref.isNullOrBlank()) colRefToIndex(ref) else nextColIdx
                            nextColIdx = currentColIdx + 1
                            cellType = p.getAttributeValue(null, "t") ?: ""
                            vBuf.setLength(0)
                            tBuf.setLength(0)
                            fBuf.setLength(0)
                        }
                        "v" -> if (inCell) inV = true
                        "t" -> if (inCell) inT = true
                        "f" -> if (inCell) inF = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell) {
                        val txt = p.text ?: ""
                        when {
                            inV -> vBuf.append(txt)
                            inT -> tBuf.append(txt)
                            inF -> fBuf.append(txt)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = p.name.substringAfter(':')
                    when (tag) {
                        "v" -> inV = false
                        "t" -> inT = false
                        "f" -> inF = false
                        "c" -> {
                            val value = when (cellType) {
                                "s" -> {
                                    val idx = vBuf.toString().trim().toIntOrNull()
                                    if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                                }
                                "inlineStr" -> tBuf.toString()
                                "b" -> if (vBuf.toString().trim() == "1") "TRUE" else "FALSE"
                                else -> {
                                    val v = vBuf.toString()
                                    val f = fBuf.toString()
                                    when {
                                        v.isNotEmpty() -> v
                                        f.isNotEmpty() -> if (f.startsWith("=")) f else "=$f"
                                        else -> tBuf.toString()
                                    }
                                }
                            }
                            if (currentColIdx in 0 until MAX_COLS && currentRowIdx in 1..MAX_ROWS * 2) {
                                val rowCells = rowsMap.getOrPut(currentRowIdx) { HashMap() }
                                rowCells[currentColIdx] = value
                            }
                            inCell = false
                        }
                    }
                }
            }
            ev = p.next()
        }

        if (rowsMap.isEmpty()) return listOf(listOf(""))
        val maxRow = min(rowsMap.keys.maxOrNull() ?: 1, MAX_ROWS)
        val out = mutableListOf<List<String>>()
        for (r in 1..maxRow) {
            val cells = rowsMap[r]
            if (cells == null || cells.isEmpty()) {
                out.add(listOf(""))
                continue
            }
            val maxCol = min(cells.keys.maxOrNull() ?: 0, MAX_COLS - 1)
            val rowList = MutableList(maxCol + 1) { "" }
            for ((c, v) in cells) {
                if (c <= maxCol) rowList[c] = v
            }
            out.add(rowList)
        }
        return out
    }

    private fun colRefToIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun normalizeRows(rawRows: List<List<String>>): Triple<List<List<String>>, Int, Boolean> {
        val total = rawRows.size
        val trimmed = rawRows.take(MAX_ROWS)
        var maxCols = 1
        for (r in trimmed) {
            if (r.size > maxCols) maxCols = min(MAX_COLS, r.size)
        }
        val normalized = trimmed.map { r ->
            List(maxCols) { idx -> if (idx < r.size) r[idx] else "" }
        }.toMutableList()

        while (normalized.isNotEmpty() && normalized.last().all { it.isEmpty() }) {
            normalized.removeAt(normalized.lastIndex)
        }
        val finalRows = if (normalized.isEmpty()) listOf(listOf("")) else normalized
        return Triple(finalRows, total, total > MAX_ROWS)
    }

    private fun newParser(xmlBytes: ByteArray): XmlPullParser {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(BufferedReader(InputStreamReader(ByteArrayInputStream(xmlBytes), StandardCharsets.UTF_8)))
        return parser
    }
}
