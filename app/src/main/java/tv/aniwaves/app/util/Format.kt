package tv.aniwaves.app.util

fun formatDuration(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatRemaining(positionSec: Int, durationSec: Int?): String? {
    val dur = durationSec ?: return null
    val left = ((dur - positionSec).coerceAtLeast(0) + 59) / 60
    return if (left <= 0) null else "${left}m left"
}
