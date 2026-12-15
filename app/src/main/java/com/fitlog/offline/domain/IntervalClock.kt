package com.fitlog.offline.domain

/** A clock anchor, rather than a background tick counter, survives page recreation. */
data class IntervalAnchor(val wallMillis: Long, val elapsedMillis: Long, val bootId: Long)

data class IntervalReading(val seconds: Long?, val clockChanged: Boolean = false)

object IntervalClock {
    fun read(anchor: IntervalAnchor?, wallMillis: Long, elapsedMillis: Long, bootId: Long): IntervalReading {
        if (anchor == null) return IntervalReading(null)
        val delta = if (bootId>=0 && anchor.bootId>=0 && anchor.bootId == bootId) elapsedMillis - anchor.elapsedMillis
                    else wallMillis - anchor.wallMillis
        if (delta < 0) return IntervalReading(null, clockChanged = true)
        return IntervalReading(delta / 1000)
    }

    fun format(seconds: Long?): String = seconds?.let {
        val value = it.coerceAtLeast(0)
        "%02d:%02d".format(java.util.Locale.ROOT, value / 60, value % 60)
    } ?: "—"
}
