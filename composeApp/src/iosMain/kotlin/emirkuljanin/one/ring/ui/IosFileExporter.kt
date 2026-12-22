package emirkuljanin.one.ring.ui

import emirkuljanin.one.ring.core.platform.FileExporter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.modalInPresentation
import platform.darwin.NSObject

/**
 * [FileExporter] with iOS's document picker, which copies the file by itself and suggests its name.
 *
 * @param presenter the app's root view controller, or null before there is one.
 */
class IosFileExporter(private val presenter: () -> UIViewController?) : FileExporter {
    /** UIKit doesn't keep its delegates alive, so this does. */
    private var delegate: PickerDelegate? = null

    override suspend fun save(path: String): Boolean = withContext(Dispatchers.Main) {
        // iOS shows nothing, and never answers, when the controller is off screen or already shows something.
        val root = presenter()?.takeIf { it.view.window != null && it.presentedViewController == null }
            ?: return@withContext false
        val isSaved = CompletableDeferred<Boolean>()
        val answers = PickerDelegate { isSaved.complete(it) }
        val picker = UIDocumentPickerViewController(
            forExportingURLs = listOf(NSURL.fileURLWithPath(path)),
            asCopy = true,
        )
        delegate = answers
        picker.delegate = answers
        picker.modalInPresentation = true // only its own buttons close it, and those always answer
        root.presentViewController(picker, animated = true, completion = null)
        try {
            isSaved.await()
        } finally {
            delegate = null
        }
    }
}

private class PickerDelegate(private val onAnswer: (Boolean) -> Unit) :
    NSObject(),
    UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) =
        onAnswer(true)

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onAnswer(false)
}
