package org.sounddoctor.domain

import kotlin.math.*

enum class Finding(val label: String) {
    NORMAL("Normal acoustic pattern"), MINOR("Minor deviation detected"),
    SIGNIFICANT("Significant anomaly detected"), REPEAT("Professional inspection recommended"),
    MISSING("Insufficient data"), UNSUPPORTED("Unsupported machine")
}

data class Limits(val minor: Double, val significant: Double)

fun limits(healthy: List<Double>): Limits? {
    if (healthy.size < 4 || healthy.any { !it.isFinite() || it !in 0.0..0.6 }) return null
    val minor = max(.15, healthy.max() + .02)
    return Limits(minor, max(.35, minor + .10))
}

fun finding(kind: Kind, distance: Double?, limits: Limits?, prior: List<Double> = emptyList()): Finding = when {
    kind == Kind.OTHER -> Finding.UNSUPPORTED
    distance == null || limits == null -> Finding.MISSING
    distance >= limits.significant && prior.takeLast(2).count { it >= limits.significant } == 2 -> Finding.REPEAT
    distance >= limits.significant -> Finding.SIGNIFICANT
    distance >= limits.minor -> Finding.MINOR
    else -> Finding.NORMAL
}

data class Comparison(val distance: Double, val cosine: Double, val euclidean: Double)

fun compare(a: DoubleArray, b: DoubleArray): Comparison {
    require(a.size == BANDS && b.size == BANDS)
    val dot = a.indices.sumOf { a[it] * b[it] }
    val norm = sqrt(a.sumOf { it * it } * b.sumOf { it * it })
    val euclidean = sqrt(a.indices.sumOf { (a[it] - b[it]).pow(2) })
    val variation = a.indices.sumOf { abs(a[it] - b[it]) } / 2
    return Comparison(variation.coerceIn(0.0, 1.0), dot / norm, euclidean)
}

fun movingMean(series: List<Double>, window: Int = 3) =
    series.indices.map { series.subList(max(0, it - window + 1), it + 1).average() }

fun shifted(series: List<Double>): Boolean {
    if (series.size < 8) return false
    val past = series.dropLast(3)
    val mean = past.average()
    val sd = sqrt(past.sumOf { (it - mean).pow(2) } / (past.size - 1))
    return series.takeLast(3).all { it > mean + max(.05, 2 * sd) }
}
