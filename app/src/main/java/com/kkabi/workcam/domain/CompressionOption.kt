package com.kkabi.workcam.domain

import kotlin.math.roundToInt

/**
 * 업무 메모용 해상도·화질 압축 옵션(순수 계산 포함).
 *
 * maxDimension == 0 이면 해상도를 줄이지 않는다(원본 해상도).
 */
enum class CompressionOption(
    val title: String,
    val description: String,
    val maxDimension: Int,
    val quality: Int
) {
    OFFICE_1600(
        title = "업무용 1600px (권장)",
        description = "최대 1600px · 품질 82% — 문서·메모 판독에 충분하고 용량은 가볍게",
        maxDimension = 1600,
        quality = 82
    ),
    SAVER_1080(
        title = "용량 절약 1080px",
        description = "최대 1080px · 품질 75% — 가장 가볍게",
        maxDimension = 1080,
        quality = 75
    ),
    ORIGINAL(
        title = "원본 해상도",
        description = "해상도 유지 · 품질 95% — 가장 선명하게",
        maxDimension = 0,
        quality = 95
    );

    /**
     * 원본 크기를 [maxDimension] 안으로 비율 유지 축소한 결과 크기.
     * 이미 작으면 확대하지 않고 그대로 둔다.
     */
    fun targetSize(srcWidth: Int, srcHeight: Int): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 0 to 0
        if (maxDimension <= 0) return srcWidth to srcHeight
        val longest = maxOf(srcWidth, srcHeight)
        if (longest <= maxDimension) return srcWidth to srcHeight
        val scale = maxDimension.toDouble() / longest.toDouble()
        val w = (srcWidth * scale).roundToInt().coerceAtLeast(1)
        val h = (srcHeight * scale).roundToInt().coerceAtLeast(1)
        return w to h
    }

    /**
     * BitmapFactory.Options.inSampleSize — 2의 거듭제곱으로 미리 줄여 디코딩해 메모리를 아낀다.
     * 원본 해상도(0)이거나 이미 작으면 1.
     */
    fun calculateInSampleSize(srcWidth: Int, srcHeight: Int): Int {
        if (srcWidth <= 0 || srcHeight <= 0) return 1
        if (maxDimension <= 0) return 1
        val longest = maxOf(srcWidth, srcHeight)
        if (longest <= maxDimension) return 1
        var sample = 1
        while (longest / (sample * 2) >= maxDimension) {
            sample *= 2
        }
        return sample
    }

    companion object {
        val DEFAULT: CompressionOption = OFFICE_1600

        fun fromName(name: String?): CompressionOption =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
