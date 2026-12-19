package emirkuljanin.one.ring.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import emirkuljanin.one.ring.ui.App

/**
 * The single Activity. Activity-bound seams (BLE permission launcher, SAF file export,
 * FLAG_SECURE) are registered here in `onCreate` and attached to the container's
 * `ActivitySeams` holder when they're built (the `architecture` skill).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as OneRingApplication).container
        setContent { App(container) }
    }
}
