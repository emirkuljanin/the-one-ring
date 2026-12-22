package emirkuljanin.one.ring.ui.charts

private const val THOUSANDS_DIGITS = 3

/** "8,200", without platform number formatters. For counts and axis values, which are never negative. */
internal fun groupedDigits(count: Int): String =
    count.toString().reversed().chunked(THOUSANDS_DIGITS).joinToString(",").reversed()
