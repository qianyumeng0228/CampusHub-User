package com.jmdx.campus.data.stailin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

data class StailinAutoProgress(
    val current: Int,
    val total: Int,
    val message: String,
    val checked: Boolean = false,
    val speedKmh: Double = 0.0
)

/**
 * 按 today 返回的路线顺序打卡。
 *
 * 速度在 7–12 km/h 内随机波动，先按每段距离计算目标时间，再逐个调用 daka。
 * 服务端用 line.lines[].id 识别打卡点，用每个点自身的 lat/lng 计算距离。
 */
object StailinAutoRunner {
    private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    suspend fun run(
        token: String,
        line: StailinLine,
        speedMinKmh: Double = 7.0,
        speedMaxKmh: Double = 12.0,
        minPaceMinPerKm: Double = 0.0,
        maxPaceMinPerKm: Double = 0.0,
        onProgress: (StailinAutoProgress) -> Unit
    ): Result<Unit> = runCatching {
        val points = line.points
        if (points.isEmpty()) throw StailinApiException("今日路线没有打卡点")
        if (speedMinKmh <= 0.0 || speedMaxKmh <= speedMinKmh) {
            throw StailinApiException("速度区间配置错误")
        }

        // 校规以 min1km/max1km（分钟/公里）给出，换算成允许的 km/h，再与 7–12 取交集。
        val allowedMin = if (maxPaceMinPerKm > 0.0) 60.0 / maxPaceMinPerKm else 0.0
        val allowedMax = if (minPaceMinPerKm > 0.0) 60.0 / minPaceMinPerKm else Double.MAX_VALUE
        val lower = maxOf(speedMinKmh, allowedMin)
        val upper = minOf(speedMaxKmh, allowedMax)
        val rangeMin = if (lower < upper) lower else speedMinKmh
        val rangeMax = if (lower < upper) upper else speedMaxKmh

        // 预生成每个点的目标累计时间和该段速度，保证速度有波动但不越界。
        val targets = LongArray(points.size)
        val speeds = DoubleArray(points.size)
        var elapsedMs = 0L
        var previousDistance = 0.0
        var lastSpeed = Random.nextDouble(rangeMin, rangeMax)
        for (index in points.indices) {
            val point = points[index]
            val deltaMeters = (point.totalDistance - previousDistance).coerceAtLeast(0.0)
            lastSpeed = nextSpeed(rangeMin, rangeMax, lastSpeed)
            speeds[index] = lastSpeed
            elapsedMs += (deltaMeters / 1000.0 / lastSpeed * 3_600_000.0).toLong()
            targets[index] = elapsedMs
            previousDistance = point.totalDistance
        }

        val startMillis = parseStartTime(line.startTime) ?: System.currentTimeMillis()
        points.forEachIndexed { index, point ->
            val speed = speeds[index]
            val speedText = String.format(Locale.US, "%.1f", speed)
            if (point.done) {
                onProgress(
                    StailinAutoProgress(
                        index + 1,
                        points.size,
                        "第 ${index + 1} 个点已打卡，跳过",
                        speedKmh = speed
                    )
                )
                return@forEachIndexed
            }

            val targetMillis = startMillis + targets[index]
            val waitMillis = targetMillis - System.currentTimeMillis()
            if (waitMillis > 0) {
                onProgress(
                    StailinAutoProgress(
                        index + 1,
                        points.size,
                        "等待第 ${index + 1} 个点，目标 ${speedText} km/h，约 ${(waitMillis / 1000 + 1)} 秒",
                        speedKmh = speed
                    )
                )
                delay(waitMillis)
            }

            onProgress(
                StailinAutoProgress(
                    index + 1,
                    points.size,
                    "正在打卡：${point.name.ifBlank { "打卡点 ${index + 1}" }}（${speedText} km/h）",
                    speedKmh = speed
                )
            )
            withContext(Dispatchers.IO) {
                StailinApi.daka(token, point).getOrThrow()
            }
            onProgress(
                StailinAutoProgress(
                    index + 1,
                    points.size,
                    "已打卡：${point.name.ifBlank { "打卡点 ${index + 1}" }}（${speedText} km/h）",
                    checked = true,
                    speedKmh = speed
                )
            )
        }
        onProgress(StailinAutoProgress(points.size, points.size, "自动打卡完成"))
        Unit
    }

    private fun nextSpeed(min: Double, max: Double, last: Double): Double {
        if (max - min < 0.1) return min
        val step = (max - min) * 0.25
        return (last + Random.nextDouble(-step, step)).coerceIn(min, max)
    }

    private fun parseStartTime(value: String?): Long? {
        if (value.isNullOrBlank() || value == "null") return null
        return runCatching {
            LocalDateTime.parse(value, timeFormat)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }
}
