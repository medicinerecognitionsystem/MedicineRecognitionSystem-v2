package np.edu.mrs.swetsandhya.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import np.edu.mrs.swetsandhya.data.MedicineApi
import np.edu.mrs.swetsandhya.data.Photo
import np.edu.mrs.swetsandhya.data.PhotoFlaw
import np.edu.mrs.swetsandhya.data.QuickText
import np.edu.mrs.swetsandhya.data.ScanException
import np.edu.mrs.swetsandhya.data.ScanResult
import np.edu.mrs.swetsandhya.data.ServerAddress
import np.edu.mrs.swetsandhya.data.quickReadNote

/** How long the upload waits for the phone to say whether there is any text. */
private const val READ_WAIT_MILLIS = 1_500L

/** A few words for the person scanning. */
data class Message(
    val text: String,
    /** The photo was held back, and [ScannerViewModel.sendAnyway] would send it. */
    val canSendAnyway: Boolean = false,
)

class PickedPhoto(val photo: Photo, val preview: Bitmap)

sealed interface ScanState {
    data object Idle : ScanState

    /**
     * The server is working. [quickNames] were read on the phone from [photo]
     * and may be wrong.
     */
    data class Scanning(
        val quickNames: List<String> = emptyList(),
        val photo: Photo? = null,
        val isTakingLonger: Boolean = false,
    ) : ScanState

    /** The server's answer. [note] tells how it differs from the quick read. */
    data class Done(
        val result: ScanResult,
        val photo: Photo,
        val note: String? = null,
    ) : ScanState

    /** No medicine, or no certain one. Stays, with the photo, until it is closed. */
    data class Unresolved(val message: String, val photo: Photo) : ScanState
}

/**
 * The scan itself: photo in, medicines or a message out. Whether the camera is
 * usable is separate and lives in the screen, so a failed gallery scan returns
 * to whatever the camera was already showing.
 */
class ScannerViewModel(
    private val server: ServerAddress,
    /** The scan at a base URL. */
    private val identifyAt: (String) -> (Photo) -> ScanResult = { MedicineApi(it)::identify },
    private val isReachable: (String) -> Boolean = { MedicineApi(it).isReachable() },
    private val quickRead: (Photo) -> QuickText = { QuickText(emptyList()) },
    private val flawOf: (Photo) -> PhotoFlaw? = { null },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private val _messages = Channel<Message>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    val typedAddress: String get() = server.typed

    private var check: Job? = null

    /** Uses [text] from the next scan on, and checks it. False if it is not an address. */
    fun saveAddress(text: String): Boolean {
        if (!server.save(text)) return false
        val baseUrl = server.baseUrl
        check?.cancel()
        check = viewModelScope.launch {
            val isReached = withContext(io) { isReachable(baseUrl) }
            say(
                if (isReached) {
                    "Connected to the server"
                } else {
                    "Can't reach the server. Check the address and Wi-Fi"
                },
            )
        }
        return true
    }

    private val _taken = MutableStateFlow<Photo?>(null)

    /** The photo of the running scan, to show instead of the camera, which is off meanwhile. */
    val taken: StateFlow<Photo?> = _taken.asStateFlow()

    /** For when the camera is back. Not during a scan. */
    fun forgetTaken() {
        _taken.value = null
    }

    /**
     * Scans the bytes [read] provides. If [closeUp] gives a part of the photo,
     * that is sent first, and the whole photo only if no medicine is found in
     * it. A photo that nothing can be read from is not sent at all. Ignored
     * while another scan is running.
     */
    fun scan(closeUp: (Photo) -> Photo? = { null }, read: suspend () -> ByteArray) =
        scan(closeUp, isChecked = true, read)

    /** Sends the photo that was held back, whatever is wrong with it. */
    fun sendAnyway() {
        val (photo, closeUp) = heldBack ?: return
        scan(closeUp, isChecked = false) { photo.bytes }
    }

    private val _picked = MutableStateFlow<PickedPhoto?>(null)

    /** A gallery photo waiting for someone to choose the part to scan. */
    val picked: StateFlow<PickedPhoto?> = _picked.asStateFlow()

    /** Opens the photo [read] provides for cropping. */
    fun pick(read: () -> ByteArray) {
        viewModelScope.launch {
            _picked.value = try {
                withContext(io) {
                    val photo = Photo.from(read())
                    photo.preview()?.let { PickedPhoto(photo, it) }
                }
            } catch (_: IOException) {
                null
            }
            if (_picked.value == null) say("Couldn't open that photo")
        }
    }

    fun cancelPick() {
        _picked.value = null
    }

    /**
     * Scans only the chosen [part] of the picked photo, given in shares of its
     * width and height. What was left out is never sent: it may be another
     * medicine.
     */
    fun scanPicked(part: Rect) {
        val photo = _picked.value?.photo ?: return
        _picked.value = null
        scan {
            if (part == WHOLE) {
                photo.bytes
            } else {
                val chosen = photo.crop {
                    Rect(
                        part.left * it.width,
                        part.top * it.height,
                        part.right * it.width,
                        part.bottom * it.height,
                    )
                }
                chosen?.bytes ?: throw IOException("Could not crop")
            }
        }
    }

    private var heldBack: Pair<Photo, (Photo) -> Photo?>? = null

    private fun scan(
        closeUp: (Photo) -> Photo?,
        isChecked: Boolean,
        read: suspend () -> ByteArray,
    ) {
        if (_state.value is ScanState.Scanning) return
        _state.value = ScanState.Scanning()
        _taken.value = null
        heldBack = null
        // Both uploads of a scan go to the same address.
        val identify = identifyAt(server.baseUrl)

        job = viewModelScope.launch {
            var quick: Job? = null
            var sent: Photo? = null
            val end = try {
                val photo = withContext(io) { Photo.from(read()) }
                _taken.value = photo
                var part = withContext(io) { closeUp(photo) }
                val first = part ?: photo
                val flaw = if (isChecked) withContext(io) { flawOf(first) } else null
                val reading = if (flaw == null) async { quickText(first) } else null
                quick = launch { showQuickRead(reading?.await(), first) }

                if (flaw != null) return@launch holdBack(photo, closeUp, flaw)
                if (isChecked && reading != null && hasNoText(reading)) {
                    // The text may be outside the brackets.
                    if (part == null || hasNoText(async { quickText(photo) })) {
                        return@launch holdBack(photo, closeUp, PhotoFlaw.NO_TEXT)
                    }
                    part = null
                }
                sent = part ?: photo
                val done = part?.let { identifyCloseUp(it, identify) } ?: run {
                    sent = photo
                    identified(photo, identify)
                }
                done.copy(note = quickReadNote(scanning.quickNames, done.result))
            } catch (error: ScanException) {
                // The quick name is taken off the screen, so say why.
                val prefix = if (scanning.quickNames.isEmpty()) "" else "Not confirmed. "
                val shown = sent
                if (error.isUnresolved && shown != null) {
                    ScanState.Unresolved(prefix + error.message, shown)
                } else {
                    say(prefix + error.message)
                    ScanState.Idle
                }
            } catch (error: PhotoCaptureException) {
                Log.w("SwetSandhya", "No photo", error)
                say("Couldn't take the photo")
                ScanState.Idle
            } catch (_: IOException) {
                say("Couldn't open that photo")
                ScanState.Idle
            }
            // A quick read that comes after the server's answer is of no use.
            quick?.cancel()
            _state.value = end
        }
    }

    private var job: Job? = null

    private val scanning get() = _state.value as? ScanState.Scanning ?: ScanState.Scanning()

    private suspend fun say(text: String) = _messages.send(Message(text))

    private suspend fun holdBack(photo: Photo, closeUp: (Photo) -> Photo?, flaw: PhotoFlaw) {
        heldBack = photo to closeUp
        _messages.send(Message(flaw.advice, canSendAnyway = true))
        _state.value = ScanState.Idle
    }

    /** Null if the phone could not read, which says nothing about the photo. */
    private suspend fun quickText(photo: Photo): QuickText? = try {
        withContext(io) { quickRead(photo) }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    /** False when in doubt, or when the phone is slow: then the server decides. */
    private suspend fun hasNoText(reading: Deferred<QuickText?>): Boolean =
        withTimeoutOrNull(READ_WAIT_MILLIS) { reading.await() }?.hasText == false

    private fun showQuickRead(read: QuickText?, photo: Photo) {
        if (read == null || read.names.isEmpty()) return
        _state.value = scanning.copy(quickNames = read.names, photo = photo)
    }

    private suspend fun identified(photo: Photo, identify: (Photo) -> ScanResult) =
        ScanState.Done(withContext(io) { identify(photo) }, photo)

    /** Null if no medicine is found. Other failures would hit the whole photo too. */
    private suspend fun identifyCloseUp(
        part: Photo,
        identify: (Photo) -> ScanResult,
    ): ScanState.Done? = try {
        identified(part, identify)
    } catch (error: ScanException) {
        if (!error.foundNothing) throw error
        _state.value = scanning.copy(isTakingLonger = true)
        say("Taking a little longer")
        null
    }

    private var lastShown: ScanState? = null

    /** Whether this result is being shown for the first time, not after a rotation. */
    fun isNew(shown: ScanState.Done): Boolean =
        (shown !== lastShown).also { lastShown = shown }

    /** Closes the result, or gives up on the scan that is running. */
    fun scanAgain() {
        job?.cancel()
        _state.value = ScanState.Idle
    }
}

/** The camera failed to deliver a photo. */
class PhotoCaptureException(cause: Throwable) : Exception(cause)
