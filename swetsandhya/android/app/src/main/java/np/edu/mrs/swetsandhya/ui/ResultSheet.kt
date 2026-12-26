package np.edu.mrs.swetsandhya.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import np.edu.mrs.swetsandhya.R
import np.edu.mrs.swetsandhya.data.Medicine
import np.edu.mrs.swetsandhya.data.ScanResult
import np.edu.mrs.swetsandhya.data.spokenSentences

/**
 * What was found, in a standard sheet that can be swiped away: the [quick] read
 * while the server works, then what it says, also when that is not a medicine.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultSheet(
    done: ScanState.Done?,
    unresolved: ScanState.Unresolved?,
    quick: ScanState.Scanning?,
    photo: ImageBitmap?,
    speaker: Speaker,
    onDismiss: () -> Unit,
) {
    // As tall as its content, so the button is never below the edge.
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val isAnswered = done != null || unresolved != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        // Light enough to keep the live viewfinder visible above the sheet.
        scrimColor = Color.Black.copy(alpha = 0.12f),
    ) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                if (done != null) {
                    done.note?.let { Note(it) }
                    done.result.medicines.forEachIndexed { index, medicine ->
                        if (index > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        MedicineDetails(medicine, isFirst = index == 0, photo) {
                            SpeechButton(speaker, done.result)
                        }
                    }
                } else if (unresolved != null) {
                    Unresolved(unresolved.message, photo)
                } else if (quick != null) {
                    QuickRead(quick, photo)
                }
            }
            PrimaryButton(
                text = if (isAnswered) "Scan another" else "Cancel",
                icon = if (isAnswered) R.drawable.ic_scan else null,
                onClick = { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } },
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }
}

/**
 * Names only. What a medicine is for and its warnings wait for the server, and
 * so does the voice.
 */
@Composable
private fun QuickRead(quick: ScanState.Scanning, photo: ImageBitmap?) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (photo != null) Thumbnail(photo)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(
                    "Not confirmed yet",
                    style = type.labelLarge,
                    color = colors.primary,
                )
                quick.quickNames.forEach {
                    // Lighter than a confirmed name.
                    MedicineName(
                        it,
                        style = type.headlineLarge.copy(
                            color = colors.onSurfaceVariant,
                            fontWeight = FontWeight.Normal,
                        ),
                    )
                }
                Text(
                    "Quick read by your phone. It may be wrong",
                    style = type.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spinner(colors.primary, Color.Transparent, 2.5.dp, Modifier.size(20.dp))
            Text(
                if (quick.isTakingLonger) {
                    "Taking a little longer"
                } else {
                    "Fetching information from the server"
                },
                style = type.bodyLarge,
            )
        }
    }
}

/** Why there is no medicine to show, beside the photo it is about. */
@Composable
private fun Unresolved(message: String, photo: ImageBitmap?) = Row(
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    // Keeps its place while the photo loads: the sheet does not move up when it grows.
    Box(Modifier.size(THUMBNAIL)) { if (photo != null) Thumbnail(photo) }
    Text(
        message,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier
            .weight(1f)
            .semantics { liveRegion = LiveRegionMode.Assertive },
    )
}

/** How the server's answer differs from the name shown before it. */
@Composable
private fun Note(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(16.dp)
                .semantics { liveRegion = LiveRegionMode.Assertive },
        )
    }
}

private val THUMBNAIL = 64.dp

@Composable
private fun Thumbnail(photo: ImageBitmap) = Image(
    bitmap = photo,
    contentDescription = "Your photo",
    contentScale = ContentScale.Crop,
    modifier = Modifier.size(THUMBNAIL).clip(MaterialTheme.shapes.medium),
)

/**
 * Only the first medicine gets the photo, the loud name and the [speechButton],
 * which covers them all.
 */
@Composable
private fun MedicineDetails(
    medicine: Medicine,
    isFirst: Boolean,
    photo: ImageBitmap?,
    speechButton: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val isPurposeBesidePhoto = isFirst && medicine.hasShortPurpose
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The photo beside the name: is this the box in your hand?
            if (isFirst && photo != null) Thumbnail(photo)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                MedicineName(
                    medicine.genericName,
                    style = if (isFirst) type.headlineLarge else type.titleLarge,
                )
                if (isPurposeBesidePhoto) {
                    Text(
                        medicine.purposeText,
                        style = type.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            // Its circle ends where the warning block ends.
            if (isFirst) speechButton()
        }

        // A long one needs the full width, and so do those of the other medicines.
        if (medicine.hasPurpose && !isPurposeBesidePhoto) {
            Paragraph(medicine.purposeText, colors.onSurfaceVariant)
        }

        if (medicine.hasWarning) {
            Surface(
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp), Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_warning), null, tint = colors.primary)
                        Text(medicine.warningTitle, style = type.titleMedium)
                    }
                    Paragraph(medicine.warningText, colors.onSurface)
                }
            }
        }

        if (!medicine.hasPurpose && !medicine.hasWarning) {
            Paragraph(medicine.noDetailsText, colors.onSurfaceVariant)
        }
    }
}

/**
 * Text with both edges straight, and space between lines that the server sent
 * separately, because each is a point of its own on the label. Hyphens keep long medical words from leaving
 * wide gaps, and need to know that the text is English on any phone.
 */
@Composable
private fun Paragraph(text: String, color: Color) =
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        text.split('\n').forEach { Point(it, color) }
    }

@Composable
private fun Point(text: String, color: Color) = Text(
    text,
    style = MaterialTheme.typography.bodyLarge.copy(
        textAlign = TextAlign.Justify,
        lineBreak = LineBreak.Paragraph,
        hyphens = Hyphens.Auto,
        localeList = LocaleList("en-US"),
    ),
    color = color,
    modifier = Modifier.fillMaxWidth(),
)

/**
 * A name that shrinks just enough to keep its longest word whole. Compose's own
 * auto-sizing would break a word before shrinking it.
 */
@Composable
private fun MedicineName(name: String, style: TextStyle) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.semantics(mergeDescendants = true) { heading() }) {
        val longest = name.split(' ').maxOf { measurer.measure(it, style).size.width }
        // A little slack, because text does not scale in exact proportion.
        val scale = ((constraints.maxWidth - 2f) / longest.coerceAtLeast(1)).coerceIn(0.6f, 1f)
        Text(name, style = style.copy(fontSize = style.fontSize * scale))
    }
}

/** Shows whether the result is being read out, and changes it. */
@Composable
private fun SpeechButton(speaker: Speaker, result: ScanResult) {
    if (speaker.state == Speaker.State.UNAVAILABLE) return
    val isSpeaking = speaker.state == Speaker.State.SPEAKING
    FilledIconButton(
        onClick = {
            if (isSpeaking) speaker.stop() else speaker.speak(result.spokenSentences())
        },
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.primary,
        ),
    ) {
        Icon(
            painterResource(if (isSpeaking) R.drawable.ic_volume_on else R.drawable.ic_volume_off),
            contentDescription = if (isSpeaking) "Stop reading aloud" else "Read aloud",
        )
    }
}
