package emirkuljanin.one.ring.ui.shell

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A name in the bottom bar, on one line at every text size. When one of [allNames] is too wide they all get smaller,
 * because a broken word is hard to read and different sizes look like a mistake. Compose's own `TextAutoSize` can't do
 * that: it only ever measures the text it belongs to.
 */
@Composable
internal fun TabLabel(name: String, allNames: List<String>) = BoxWithConstraints(Modifier.padding(horizontal = 4.dp)) {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current
    val size = remember(measurer, allNames, style, constraints.maxWidth) {
        measurer.sizeThatFits(allNames, style, constraints.maxWidth)
    }
    Text(name, fontSize = size, maxLines = 1, softWrap = false)
}

/** The largest size, up to the one of [style], at which each of [names] is at most [maxWidth] pixels wide. */
private fun TextMeasurer.sizeThatFits(names: List<String>, style: TextStyle, maxWidth: Int): TextUnit {
    fun fits(size: TextUnit) = names.all {
        measure(it, style.copy(fontSize = size), softWrap = false, maxLines = 1).size.width <= maxWidth
    }
    return generateSequence(style.fontSize.value) { it - STEP_SP }.first { it <= SMALLEST_SP || fits(it.sp) }.sp
}

private const val SMALLEST_SP = 6f
private const val STEP_SP = 0.5f
