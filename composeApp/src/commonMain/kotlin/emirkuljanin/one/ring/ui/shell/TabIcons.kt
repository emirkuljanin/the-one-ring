package emirkuljanin.one.ring.ui.shell

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The icons of the bottom bar: our own drawings, as lines of one width on a grid of 24 by 24. They have no colour of
 * their own, because `Icon` tints them. As Kotlin code they work the same on Android and iOS, without resource files.
 */
internal object TabIcons {
    /** A sun: the day, next to the moon of Sleep. */
    val Today = lineIcon(
        "Today",
        "M8 12 a4 4 0 1 0 8 0 a4 4 0 1 0 -8 0 " +
            "M12 2.5 V4.5 M12 19.5 V21.5 M2.5 12 H4.5 M19.5 12 H21.5 " +
            "M5.3 5.3 L6.7 6.7 M17.3 17.3 L18.7 18.7 M5.3 18.7 L6.7 17.3 M17.3 6.7 L18.7 5.3",
    )

    /** A crescent moon. */
    val Sleep = lineIcon("Sleep", "M20.5 14 A8.8 8.8 0 1 1 10 3.5 A7.43 7.43 0 0 0 20.5 14 Z")

    val Heart = lineIcon(
        "Heart",
        "M12 20.5 C5.5 15.8 3 12.6 3 9 C3 6.2 5.2 4 7.8 4 C9.5 4 11.1 4.9 12 6.4 " +
            "C12.9 4.9 14.5 4 16.2 4 C18.8 4 21 6.2 21 9 C21 12.6 18.5 15.8 12 20.5 Z",
    )

    /** A drop of blood, with a glint. */
    val Spo2 = lineIcon(
        "SpO2",
        "M12 2.8 C15.5 6.8 18.7 10.6 18.7 14.6 A6.7 6.7 0 0 1 5.3 14.6 C5.3 10.6 8.5 6.8 12 2.8 Z " +
            "M8.8 14.8 A3.2 3.2 0 0 0 12 18",
    )

    /** Someone walking. */
    val Activity = lineIcon(
        "Activity",
        "M11.7 4 a1.8 1.8 0 1 0 3.6 0 a1.8 1.8 0 1 0 -3.6 0 " +
            "M12.6 8.8 L11.3 14 L14.6 17 L15.8 21.5 M11.3 14 L10.4 17.8 L7.4 21.5 " +
            "M8 13 L9 10.2 L12.6 8.8 L15 11.6 L18 12.4",
    )

    /** The ring, with its sensors on the inside. */
    val Device = lineIcon(
        "Device",
        "M2.8 12 a9.2 9.2 0 1 0 18.4 0 a9.2 9.2 0 1 0 -18.4 0 " +
            "M6.3 12 a5.7 5.7 0 1 0 11.4 0 a5.7 5.7 0 1 0 -11.4 0 " +
            "M9.8 14 L9.8 14 M12 14.8 L12 14.8 M14.2 14 L14.2 14",
    )

    private fun lineIcon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, SIZE.dp, SIZE.dp, viewportWidth = SIZE, viewportHeight = SIZE)
            .addPath(
                addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = LINE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()

    private const val SIZE = 24f
    private const val LINE = 1.8f
}
