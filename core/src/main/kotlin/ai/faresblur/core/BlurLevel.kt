package ai.faresblur.core

/**
 * How hard the on-screen guard blurs the pixels of a blocked screen.
 *
 * The shield never keeps a readable copy of the screen: a captured frame is
 * immediately shrunk to a tiny tile, which is then stretched back over the
 * display. [tileDivisor] is how many times smaller that tile is (bigger means
 * blurrier) and [smoothing] is the radius of the box blur applied to the tile.
 */
enum class BlurLevel(val key: String, val tileDivisor: Int, val smoothing: Int) {
    LIGHT("light", 14, 1),
    MEDIUM("medium", 24, 2),
    STRONG("strong", 40, 3);

    companion object {
        fun fromKey(key: String?): BlurLevel = entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}
