package np.edu.mrs.swetsandhya.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlinx.coroutines.launch

// Joined with no-break spaces, so if it needs a second line the example moves whole.
private const val HELP =
    "The port is 8000 unless you add one, such\u00A0as\u00A0192.168.1.5:8001"
private const val REFUSED = "Enter an address such as 192.168.1.5"

/**
 * Asks where the backend is, in the same kind of sheet as a result. [onSave]
 * returns false if the text is not an address.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerSheet(typed: String, onSave: (String) -> Boolean, onClose: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var text by rememberSaveable { mutableStateOf(typed) }
    var isRefused by rememberSaveable { mutableStateOf(false) }
    val save: () -> Unit = {
        if (onSave(text)) {
            keyboard?.hide()
            scope.launch { sheet.hide() }.invokeOnCompletion { onClose() }
        } else {
            isRefused = true
        }
    }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheet,
        // Light enough to keep the live viewfinder visible above the sheet.
        scrimColor = Color.Black.copy(alpha = 0.12f),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            Text(
                "Update address",
                modifier = Modifier.semantics { heading() },
                style = type.titleLarge,
                color = colors.onSurface,
            )
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    isRefused = false
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .semantics { if (isRefused) error(REFUSED) },
                label = { Text("Server's IP") },
                placeholder = { Text("192.168.1.5") },
                isError = isRefused,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { save() }),
                singleLine = true,
            )
            // Not the field's own supporting text, which is indented.
            Text(
                if (isRefused) REFUSED else HELP,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                // Tight enough to fit on one line of most phones.
                style = type.bodySmall.copy(letterSpacing = 0.01.em),
                color = if (isRefused) colors.error else colors.onSurfaceVariant,
            )
            PrimaryButton("Save", icon = null, save, Modifier.padding(vertical = 16.dp))
        }
    }
}
