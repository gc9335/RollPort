package studio.rollport

import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs

private data class BurstNumber(
    val prefix: String,
    val number: Int,
    val hexadecimal: Boolean
)

private fun burstNumber(shot: Shot): BurstNumber? {
    val cover = shot.cover
    val raw = shot.companionRaw
    val photo = if (cover.staAlias && raw != null && !raw.staAlias) raw else cover
    val stem = photo.name.substringBeforeLast('.').uppercase(Locale.ROOT)

    if (stem.startsWith("Z_") && stem.length == 8) {
        val digits = stem.substring(2)
        if (!digits.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return BurstNumber("Z_", digits.toInt(16), true)
    }

    if (stem.length < 4) return null
    val digits = stem.takeLast(4)
    if (!digits.all { it in '0'..'9' }) return null
    return BurstNumber(stem.dropLast(4), digits.toInt(), false)
}

private class BurstSecond(
    val time: LocalDateTime,
    val first: Shot,
    val serial: BurstNumber
) {
    val members = arrayListOf(first)
    var low = serial.number
        private set
    var high = serial.number
        private set
    private var last = serial.number
    private var direction = 0

    fun sameSource(shot: Shot, number: BurstNumber): Boolean =
        first.cover.storageId == shot.cover.storageId &&
            first.cover.parentId == shot.cover.parentId &&
            serial.prefix == number.prefix &&
            serial.hexadecimal == number.hexadecimal

    fun append(shot: Shot, number: BurstNumber): Boolean {
        if (!sameSource(shot, number)) return false
        val step = number.number - last
        if (abs(step) != 1 || direction != 0 && step != direction) return false

        direction = step
        last = number.number
        low = minOf(low, last)
        high = maxOf(high, last)
        members.add(shot)
        return true
    }
}

internal fun burstGroups(shots: List<Shot>): Map<Long, List<Shot>> {
    if (shots.size < 3) return emptyMap()
    // A burst requires a dense second. Most cards have no such neighbour at
    // all. Avoid parsing every filename and allocating per-shot candidates.
    if ((1 until shots.size).none { i ->
            val time = shots[i].captured
            time != null && time == shots[i - 1].captured
        }) return emptyMap()

    val result = linkedMapOf<Long, List<Shot>>()
    var pending: BurstSecond? = null
    var previous: BurstSecond? = null
    var candidate = ArrayList<Shot>()
    var timeDirection = 0
    var numberDirection = 0
    var dense = false

    fun finish() {
        if (candidate.size >= 3 && dense) {
            result[candidate.first().id] = candidate
        }
        candidate = ArrayList()
        previous = null
        timeDirection = 0
        numberDirection = 0
        dense = false
    }

    fun accept(second: BurstSecond) {
        val prior = previous
        if (prior != null) {
            val timeStep = second.time.toLocalTime().toSecondOfDay() -
                prior.time.toLocalTime().toSecondOfDay()

            val numberStep = when {
                second.low == prior.high + 1 -> 1
                second.high == prior.low - 1 -> -1
                else -> 0
            }

            val continuous =
                prior.sameSource(second.first, second.serial) &&
                    prior.time.toLocalDate() == second.time.toLocalDate() &&
                    abs(timeStep) == 1 &&
                    (timeDirection == 0 || timeDirection == timeStep) &&
                    numberStep != 0 &&
                    (numberDirection == 0 || numberDirection == numberStep) &&
                    (prior.members.size >= 2 || second.members.size >= 2)

            if (continuous) {
                timeDirection = timeStep
                numberDirection = numberStep
            } else {
                finish()
            }
        }

        candidate.addAll(second.members)
        if (second.members.size >= 2) dense = true
        previous = second
    }

    for (shot in shots) {
        val time = shot.captured
        val number = burstNumber(shot)

        if (time == null || number == null) {
            pending?.let { accept(it) }
            pending = null
            finish()
            continue
        }

        val current = pending
        if (current != null) {
            if (current.time == time && current.append(shot, number)) continue
            accept(current)
        }
        pending = BurstSecond(time, shot, number)
    }

    pending?.let { accept(it) }
    finish()
    return result
}

internal fun collapseBursts(
    shots: List<Shot>,
    groups: Map<Long, List<Shot>>,
    expanded: Set<Long>
): List<Shot> {
    if (shots.isEmpty() || groups.isEmpty()) return shots

    val hidden = HashSet<Long>()
    for ((coverId, members) in groups) {
        if (coverId in expanded) continue
        for (member in members) {
            if (member.id != coverId) hidden.add(member.id)
        }
    }

    if (hidden.isEmpty()) return shots
    return shots.filterNot { it.id in hidden }
}
