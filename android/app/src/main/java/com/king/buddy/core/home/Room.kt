package com.king.buddy.core.home

/** A piece of furniture for the bunny's room, unlocked at a level. */
data class RoomItem(val id: String, val emoji: String, val name: String, val unlock: Int)

/**
 * The bunny's little room: a window with the real sky (time of day and your weather), a
 * wooden floor, and furniture that unlocks as it levels up. Real rabbits love hay racks,
 * hiding in tunnels and cardboard castles, so those are in here too.
 */
object Room {
    val ITEMS = listOf(
        RoomItem("rug", "🧶", "Cosy rug", 2),
        RoomItem("plant", "🪴", "Potted plant", 3),
        RoomItem("bed", "🛏️", "Bunny bed", 4),
        RoomItem("lights", "✨", "Fairy lights", 5),
        RoomItem("shelf", "📚", "Little shelf", 6),
        RoomItem("hay", "🌾", "Hay rack", 7),
        RoomItem("castle", "🏰", "Cardboard castle", 8),
        RoomItem("lamp", "💡", "Floor lamp", 10),
    )

    /** Wallpaper colours, all soft enough that text on the stage stays easy to read. */
    val WALLS = linkedMapOf(
        "blush" to ("Blush" to 0xFFFDE8EFL),
        "mint" to ("Mint" to 0xFFE4F4EBL),
        "sky" to ("Sky" to 0xFFE4EEFBL),
        "butter" to ("Butter" to 0xFFFFF4DAL),
        "lilac" to ("Lilac" to 0xFFEEE7FAL),
    )

    fun wall(id: String): Long = (WALLS[id] ?: WALLS.getValue("blush")).second

    /** Items you have unlocked and not hidden. */
    fun shown(level: Int, hidden: Set<String>): Set<String> =
        ITEMS.filter { it.unlock <= level && it.id !in hidden }.map { it.id }.toSet()

    fun newlyUnlocked(oldLevel: Int, newLevel: Int): List<String> =
        if (newLevel <= oldLevel) emptyList() else ITEMS.filter { it.unlock in (oldLevel + 1)..newLevel }.map { "${it.emoji} ${it.name}" }

    /** How bright it is outside: 0 at night, 1 around midday, with a soft dawn and dusk. */
    fun daylight(hour: Int, minute: Int): Float {
        val h = hour + minute / 60f
        return when {
            h < 5.5f || h >= 20.5f -> 0f
            h < 7.5f -> (h - 5.5f) / 2f
            h < 17.5f -> 1f
            else -> 1f - (h - 17.5f) / 3f
        }.coerceIn(0f, 1f)
    }

    /** "night", "dawn", "day" or "dusk", for the colours of the sky. */
    fun skyPhase(hour: Int, minute: Int): String {
        val h = hour + minute / 60f
        return when {
            h < 5.5f || h >= 20.5f -> "night"
            h < 8f -> "dawn"
            h < 17f -> "day"
            else -> "dusk"
        }
    }

    /** Where the sun or moon sits across the window, 0 (left) .. 1 (right). */
    fun skyArc(hour: Int, minute: Int): Float {
        val h = hour + minute / 60f
        val dayFrac = ((h - 6f) / 14f)
        val nightFrac = (((h + 24f - 20f) % 24f) / 10f)
        return (if (h in 6f..20f) dayFrac else nightFrac).coerceIn(0f, 1f)
    }
}
