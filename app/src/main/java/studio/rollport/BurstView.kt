package studio.rollport

/** Filtering out one frame must never turn its neighbours into a new burst. */
internal fun visibleBurstGroups(
    source: List<Shot>, visible: List<Shot>, groups: Map<Long, List<Shot>>
): Map<Long, List<Shot>> {
    if (groups.isEmpty() || visible.isEmpty()) return emptyMap()
    if (visible === source) return groups
    val complete = linkedMapOf<Long, List<Shot>>()
    for (i in visible.indices) {
        val cover = visible[i].id
        val members = groups[cover] ?: continue
        if (members.size <= visible.size - i && members.indices.all { visible[i + it].id == members[it].id }) {
            complete[cover] = members
        }
    }
    return complete
}

/** View-only projection. Every other operation uses the original IDs, including RAW-first pairs. */
internal class BurstView(
    shots: List<Shot>,
    val groups: Map<Long, List<Shot>>,
    private val expanded: Set<Long>
) {
    val tiles = collapseBursts(shots, groups, expanded)

    fun isFolded(id: Long) = id in groups && id !in expanded

    fun tileId(id: Long): Long {
        for ((cover, members) in groups) {
            if (cover !in expanded && members.any { it.id == id }) return cover
        }
        return id
    }

    fun countIn(rows: List<Shot>): Int {
        if (groups.isEmpty()) return rows.size
        return rows.sumOf { if (isFolded(it.id)) groups.getValue(it.id).size else 1 }
    }

    fun tileSelection(actual: Set<Long>): Set<Long> {
        if (actual.isEmpty() || groups.isEmpty()) return actual
        val ids = actual.toMutableSet()
        for ((cover, members) in groups) {
            if (cover in expanded) continue
            for (shot in members) if (shot.id != cover) ids.remove(shot.id)
        }
        return ids
    }

    fun realSelection(tileIds: Set<Long>): Set<Long> {
        if (tileIds.isEmpty() || groups.isEmpty()) return tileIds
        val ids = linkedSetOf<Long>()
        for (id in tileIds) {
            if (isFolded(id)) groups.getValue(id).mapTo(ids) { it.id } else ids.add(id)
        }
        return ids
    }
}
