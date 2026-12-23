package np.edu.mrs.swetsandhya.data

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** What the phone read: medicine [names], and whether there was any text at all. */
data class QuickText(val names: List<String>, val hasText: Boolean = true)

/** Reads medicine names on the phone itself, with ML Kit. */
class QuickReader(context: Context) {
    private val names by lazy {
        QuickNames(context.assets.open("quick_names.txt").use { it.readBytes().decodeToString() })
    }
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /** The text in [photo]. Blocking: call it off the main thread. */
    fun read(photo: Photo): QuickText {
        val bitmap = photo.preview() ?: return QuickText(emptyList())
        val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
        val lines = text.textBlocks.flatMap { block -> block.lines.map { it.text } }
        return QuickText(names.find(lines), hasText = lines.any { it.any(Char::isLetter) })
    }
}
