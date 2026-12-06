package com.asxar.azam.projection

import android.media.Image
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DetectedVisualBox(
    val id: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val confidence: Float,
    val clusterCells: Int,
    val zoneLabel: String
)

data class VisionScanResult(
    val boxes: List<DetectedVisualBox>,
    val processTimeMs: Int,
    val frameWidth: Int,
    val frameHeight: Int,
    val timestampMs: Long
)

object ScreenDetectionBus {
    private val _liveBoxes = MutableStateFlow<List<DetectedVisualBox>>(emptyList())
    val liveBoxes: StateFlow<List<DetectedVisualBox>> = _liveBoxes.asStateFlow()

    private val _lastScanResult = MutableStateFlow<VisionScanResult?>(null)
    val lastScanResult: StateFlow<VisionScanResult?> = _lastScanResult.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _alertActive = MutableStateFlow(false)
    val alertActive: StateFlow<Boolean> = _alertActive.asStateFlow()

    fun publishScan(result: VisionScanResult, showAlertPulse: Boolean) {
        _liveBoxes.value = result.boxes
        _lastScanResult.value = result
        _lastError.value = null
        _alertActive.value = showAlertPulse && result.boxes.isNotEmpty()
    }

    fun publishError(message: String) {
        _lastError.value = message
    }

    fun clearError() {
        _lastError.value = null
    }

    fun clearAll() {
        _liveBoxes.value = emptyList()
        _lastScanResult.value = null
        _alertActive.value = false
    }
}

object EnemyVisionAnalyzer {

    private const val GRID_COLS = 64
    private const val GRID_ROWS = 36

    fun analyzeRgbaImage(image: Image, sensitivity: Float): VisionScanResult {
        val startMs = SystemClock.elapsedRealtime()
        val width = image.width.coerceAtLeast(1)
        val height = image.height.coerceAtLeast(1)

        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        val sens = sensitivity.coerceIn(0.2f, 1.0f)
        val minRed = (198f - sens * 62f).roundToInt()
        val minRedDelta = (70f - sens * 36f).roundToInt()
        val minBlueDelta = (minRedDelta * 0.45f).roundToInt()
        val minClusterCells = when {
            sens >= 0.78f -> 2
            sens >= 0.45f -> 3
            else -> 4
        }

        val totalCells = GRID_COLS * GRID_ROWS
        val hotGrid = BooleanArray(totalCells)
        val visited = BooleanArray(totalCells)

        // Scan 6%..93% vertical band to avoid top status bar / bottom system bar noise
        val yStart = (height * 0.06f).toInt()
        val yEnd = (height * 0.93f).toInt().coerceAtLeast(yStart + 1)
        val ySpan = (yEnd - yStart).coerceAtLeast(1)
        val capacity = buffer.capacity()

        for (row in 0 until GRID_ROWS) {
            val py = (yStart + ((row + 0.5f) / GRID_ROWS) * ySpan).toInt().coerceIn(0, height - 1)
            val rowBase = py * rowStride
            for (col in 0 until GRID_COLS) {
                val px = (((col + 0.5f) / GRID_COLS) * width).toInt().coerceIn(0, width - 1)
                val offset = rowBase + px * pixelStride
                if (offset + 2 >= capacity) continue

                val r = buffer.get(offset).toInt() and 0xFF
                val g = buffer.get(offset + 1).toInt() and 0xFF
                val b = buffer.get(offset + 2).toInt() and 0xFF

                if (r >= minRed && (r - g) >= minRedDelta && (r - b) >= minBlueDelta) {
                    hotGrid[row * GRID_COLS + col] = true
                }
            }
        }

        val queue = IntArray(totalCells)
        val maxClusterArea = (totalCells * 0.07f).toInt().coerceAtLeast(10)
        val rawCandidates = mutableListOf<DetectedVisualBox>()
        var nextId = 1

        for (startIdx in 0 until totalCells) {
            if (!hotGrid[startIdx] || visited[startIdx]) continue

            var qHead = 0
            var qTail = 0
            queue[qTail++] = startIdx
            visited[startIdx] = true

            var minCol = GRID_COLS
            var maxCol = 0
            var minRow = GRID_ROWS
            var maxRow = 0
            var count = 0

            while (qHead < qTail) {
                val idx = queue[qHead++]
                val r = idx / GRID_COLS
                val c = idx % GRID_COLS
                count++

                minCol = min(minCol, c)
                maxCol = max(maxCol, c)
                minRow = min(minRow, r)
                maxRow = max(maxRow, r)

                // 4-neighbor BFS
                if (c > 0) {
                    val left = idx - 1
                    if (hotGrid[left] && !visited[left]) {
                        visited[left] = true
                        queue[qTail++] = left
                    }
                }
                if (c + 1 < GRID_COLS) {
                    val right = idx + 1
                    if (hotGrid[right] && !visited[right]) {
                        visited[right] = true
                        queue[qTail++] = right
                    }
                }
                if (r > 0) {
                    val up = idx - GRID_COLS
                    if (hotGrid[up] && !visited[up]) {
                        visited[up] = true
                        queue[qTail++] = up
                    }
                }
                if (r + 1 < GRID_ROWS) {
                    val down = idx + GRID_COLS
                    if (hotGrid[down] && !visited[down]) {
                        visited[down] = true
                        queue[qTail++] = down
                    }
                }
            }

            if (count in minClusterCells..maxClusterArea) {
                val padX = 1.1f / GRID_COLS
                val padY = 1.2f / GRID_ROWS
                val leftNorm = ((minCol.toFloat() / GRID_COLS) - padX).coerceIn(0.02f, 0.94f)
                val rightNorm = (((maxCol + 1).toFloat() / GRID_COLS) + padX).coerceIn(leftNorm + 0.04f, 0.98f)

                val topInBand = minRow.toFloat() / GRID_ROWS
                val bottomInBand = (maxRow + 1).toFloat() / GRID_ROWS
                val topNorm = (0.06f + topInBand * 0.87f - padY).coerceIn(0.03f, 0.92f)
                val bottomNorm = (0.06f + bottomInBand * 0.87f + padY).coerceIn(topNorm + 0.05f, 0.96f)

                val centerX = (leftNorm + rightNorm) * 0.5f
                val centerY = (topNorm + bottomNorm) * 0.5f
                val horizZone = when {
                    centerX < 0.33f -> "Left"
                    centerX > 0.67f -> "Right"
                    else -> "Mid"
                }
                val vertZone = when {
                    centerY < 0.36f -> "Top"
                    centerY > 0.66f -> "Low"
                    else -> "Center"
                }

                val widthNorm = rightNorm - leftNorm
                val heightNorm = bottomNorm - topNorm
                if (widthNorm <= 0.34f && heightNorm <= 0.44f) {
                    val confidence = (0.54f + (count.coerceAtMost(24) / 24f) * 0.42f).coerceIn(0.55f, 0.97f)
                    rawCandidates += DetectedVisualBox(
                        id = nextId++,
                        leftNorm = leftNorm,
                        topNorm = topNorm,
                        rightNorm = rightNorm,
                        bottomNorm = bottomNorm,
                        confidence = confidence,
                        clusterCells = count,
                        zoneLabel = "$vertZone · $horizZone"
                    )
                }
            }
        }

        val topBoxes = rawCandidates
            .sortedByDescending { it.confidence }
            .take(5)
            .mapIndexed { idx, box -> box.copy(id = idx + 1) }

        val elapsed = (SystemClock.elapsedRealtime() - startMs).toInt().coerceAtLeast(1)
        return VisionScanResult(
            boxes = topBoxes,
            processTimeMs = elapsed,
            frameWidth = width,
            frameHeight = height,
            timestampMs = SystemClock.elapsedRealtime()
        )
    }
}
