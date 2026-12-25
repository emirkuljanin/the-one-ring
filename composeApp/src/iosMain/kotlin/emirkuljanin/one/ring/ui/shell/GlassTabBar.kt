package emirkuljanin.one.ring.ui.shell

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIColor
import platform.UIKit.UIDevice
import platform.UIKit.UIImage
import platform.UIKit.UIImageRenderingMode
import platform.UIKit.UITabBar
import platform.UIKit.UITabBarDelegateProtocol
import platform.UIKit.UITabBarItem
import platform.darwin.NSObject

/** Apple's own bar where it is made of glass, from iOS 26. Older iPhones keep the bar that Android has. */
internal fun glassTabBar(): FloatingTabBar? {
    val iosVersion = UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0
    if (iosVersion < FIRST_IOS_WITH_GLASS) return null
    return { items, selected, onSelect -> GlassTabBar(items, selected, onSelect) }
}

/** Placed over the canvas that Compose draws on, not in a hole in it: glass needs the screen behind it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun GlassTabBar(items: List<TabBarItem>, selected: Int, onSelect: (Int) -> Unit) {
    val images = items.map { iconImage(rememberVectorPainter(it.icon)) }
    val accent = MaterialTheme.colorScheme.primary.toUIColor()
    val taps = remember { TabTaps() } // UITabBar doesn't keep its delegate alive
    val homeIndicator = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    UIKitView(
        factory = {
            UITabBar().apply {
                delegate = taps
                val tabs = items.mapIndexed { index, item -> UITabBarItem(item.name, images[index], index.toLong()) }
                setItems(tabs, animated = false)
            }
        },
        modifier = Modifier.fillMaxWidth().height(BAR_HEIGHT.dp + homeIndicator),
        update = { bar ->
            taps.onSelect = onSelect
            bar.tintColor = accent
            bar.selectedItem = bar.items?.getOrNull(selected) as? UITabBarItem
        },
        properties = UIKitInteropProperties(
            interactionMode = UIKitInteropInteractionMode.NonCooperative, // nothing scrolls from the bar
            isNativeAccessibilityEnabled = true, // VoiceOver reads Apple's tabs
            placedAsOverlay = true,
        ),
    )
}

private class TabTaps :
    NSObject(),
    UITabBarDelegateProtocol {
    var onSelect: (Int) -> Unit = {}

    override fun tabBar(tabBar: UITabBar, didSelectItem: UITabBarItem) {
        onSelect(didSelectItem.tag.toInt())
    }
}

/** Our icon as an image without a colour of its own: the bar tints it. */
@Composable
private fun iconImage(icon: Painter): UIImage? {
    val density = LocalDensity.current
    return remember(icon, density.density) { icon.toUIImage(density) } // the text size doesn't change an icon
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun Painter.toUIImage(density: Density): UIImage? {
    val side = with(density) { ICON_SIZE.dp.roundToPx() }
    val bitmap = ImageBitmap(side, side)
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(side.toFloat(), side.toFloat())) {
        draw(size)
    }
    val png = Image.makeFromBitmap(bitmap.asSkiaBitmap()).encodeToData()?.bytes ?: return null
    val data = png.usePinned { NSData.create(bytes = it.addressOf(0), length = png.size.toULong()) }
    return UIImage.imageWithData(data, scale = density.density.toDouble())
        ?.imageWithRenderingMode(UIImageRenderingMode.UIImageRenderingModeAlwaysTemplate)
}

private fun Color.toUIColor() =
    UIColor(red = red.toDouble(), green = green.toDouble(), blue = blue.toDouble(), alpha = alpha.toDouble())

private const val FIRST_IOS_WITH_GLASS = 26
private const val BAR_HEIGHT = 49 // a UITabBar without the space for the home indicator
private const val ICON_SIZE = 24
