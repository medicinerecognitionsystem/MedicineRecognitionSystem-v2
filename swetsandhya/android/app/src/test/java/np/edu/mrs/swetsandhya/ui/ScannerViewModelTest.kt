package np.edu.mrs.swetsandhya.ui

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import np.edu.mrs.swetsandhya.data.FakePreferences
import np.edu.mrs.swetsandhya.data.ImageFormat
import np.edu.mrs.swetsandhya.data.Medicine
import np.edu.mrs.swetsandhya.data.Photo
import np.edu.mrs.swetsandhya.data.PhotoFlaw
import np.edu.mrs.swetsandhya.data.QuickText
import np.edu.mrs.swetsandhya.data.ScanException
import np.edu.mrs.swetsandhya.data.ScanResult
import np.edu.mrs.swetsandhya.data.ServerAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScannerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val result = ScanResult(listOf(Medicine("Ibuprofen", "Pain", "Ulcers")))

    private val server = ServerAddress(FakePreferences(), "http://built.in:8000")

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun viewModel(identify: (Photo) -> ScanResult) =
        ScannerViewModel(server, { identify }, io = dispatcher)

    /** Every state shown during one scan in which the phone reads [quick]. */
    private fun TestScope.states(
        quick: () -> QuickText,
        identify: (Photo) -> ScanResult,
    ): Pair<List<ScanState>, ScannerViewModel> {
        val viewModel = ScannerViewModel(server, { identify }, quickRead = { quick() }, io = dispatcher)
        val seen = mutableListOf<ScanState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.toList(seen)
        }
        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()
        return seen to viewModel
    }

    @Test
    fun `a name read on the phone is shown until the server corrects it`() = runTest(dispatcher) {
        val (seen, _) = states({ QuickText(listOf("Naproxen")) }) {
            // Nothing in the close-up, so the quick read gets its turn.
            if (it === part) throw ScanException("Nothing", foundNothing = true)
            result
        }

        val quick = seen.filterIsInstance<ScanState.Scanning>().last { it.quickNames.isNotEmpty() }
        assertEquals(listOf("Naproxen"), quick.quickNames)
        assertSame(part, quick.photo)
        val done = seen.last() as ScanState.Done
        assertEquals(result, done.result)
        assertEquals("Corrected. The quick read said Naproxen", done.note)
    }

    @Test
    fun `an unconfirmed name goes away when the server fails`() = runTest(dispatcher) {
        val (seen, viewModel) = states({ QuickText(listOf("Ibuprofen")) }) {
            if (it === part) throw ScanException("Nothing", foundNothing = true)
            throw ScanException("The server took too long")
        }

        assertEquals(ScanState.Idle, seen.last())
        assertEquals("Taking a little longer", viewModel.messages.first().text)
        assertEquals("Not confirmed. The server took too long", viewModel.messages.first().text)
    }

    @Test
    fun `a quick read that fails does not stop the scan`() = runTest(dispatcher) {
        val (seen, _) = states({ error("No model") }) { result }

        assertEquals(result, (seen.last() as ScanState.Done).result)
    }

    @Test
    fun `a flawed photo is held back, and sent only when asked`() = runTest(dispatcher) {
        val sent = mutableListOf<ByteArray>()
        val viewModel = ScannerViewModel(
            server,
            { { sent += it.bytes; result } },
            flawOf = { PhotoFlaw.BLURRY },
            io = dispatcher,
        )

        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()
        assertEquals(0, sent.size)
        assertEquals(Message("Too blurry. Hold steady", true), viewModel.messages.first())
        assertEquals(ScanState.Idle, viewModel.state.value)

        viewModel.sendAnyway()
        advanceUntilIdle()
        assertSame(part.bytes, sent.single())
        assertEquals(result, (viewModel.state.value as ScanState.Done).result)
    }

    /** What is sent when the phone finds text in the photos [hasText] picks. */
    private fun TestScope.sent(hasText: (Photo) -> Boolean): Pair<List<Photo>, ScannerViewModel> {
        val sent = mutableListOf<Photo>()
        val viewModel = ScannerViewModel(
            server,
            { { sent += it; result } },
            quickRead = { QuickText(emptyList(), hasText(it)) },
            io = dispatcher,
        )
        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()
        return sent to viewModel
    }

    @Test
    fun `a photo without any text is held back`() = runTest(dispatcher) {
        val (sent, viewModel) = sent { false }

        assertEquals(0, sent.size)
        assertEquals("No text found. Move closer", viewModel.messages.first().text)
    }

    @Test
    fun `text only outside the brackets goes straight to the whole photo`() = runTest(dispatcher) {
        val (sent, _) = sent { it !== part }

        assertSame(jpeg, sent.single().bytes)
    }

    @Test
    fun `a scan can be given up`() = runTest(dispatcher) {
        val viewModel = viewModel { result }

        viewModel.scan { jpeg }
        viewModel.scanAgain()
        advanceUntilIdle()

        assertEquals(ScanState.Idle, viewModel.state.value)
    }

    @Test
    fun `a scan shows its result, and scan again clears it`() = runTest(dispatcher) {
        val viewModel = viewModel { result }

        viewModel.scan { jpeg }
        assertEquals(ScanState.Scanning(), viewModel.state.value)
        advanceUntilIdle()
        val done = viewModel.state.value as ScanState.Done
        assertEquals(result, done.result)
        assertSame(jpeg, done.photo.bytes)

        viewModel.scanAgain()
        assertEquals(ScanState.Idle, viewModel.state.value)
    }

    @Test
    fun `the photo of a scan stands in for the camera, and never in the next scan`() =
        runTest(dispatcher) {
            val viewModel = viewModel { result }
            viewModel.scan(closeUp = { part }) { jpeg }
            assertEquals(null, viewModel.taken.value)
            advanceUntilIdle()
            // All of it, not the part that was sent.
            assertSame(jpeg, viewModel.taken.value?.bytes)

            viewModel.scanAgain()
            viewModel.scan { jpeg }
            assertEquals(null, viewModel.taken.value)
            advanceUntilIdle()
            viewModel.forgetTaken()
            assertEquals(null, viewModel.taken.value)
        }

    @Test
    fun `a second scan is ignored while one is running`() = runTest(dispatcher) {
        var uploads = 0
        val viewModel = viewModel { uploads++; result }

        viewModel.scan { jpeg }
        viewModel.scan { jpeg }
        advanceUntilIdle()

        assertEquals(1, uploads)
    }

    private val part = Photo(jpeg.copyOf(), ImageFormat.JPEG)

    @Test
    fun `a medicine found in the close-up needs no second upload`() = runTest(dispatcher) {
        val sent = mutableListOf<ByteArray>()
        val viewModel = viewModel { sent += it.bytes; result }

        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()

        assertSame(part.bytes, sent.single())
        assertSame(part, (viewModel.state.value as ScanState.Done).photo)
    }

    @Test
    fun `the whole photo is sent when the close-up has no medicine`() = runTest(dispatcher) {
        val sent = mutableListOf<ByteArray>()
        val viewModel = viewModel {
            sent += it.bytes
            if (it === part) throw ScanException("Nothing", foundNothing = true)
            result
        }

        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()

        assertEquals(2, sent.size)
        assertEquals("Taking a little longer", viewModel.messages.first().text)
        assertSame(jpeg, (viewModel.state.value as ScanState.Done).photo.bytes)
    }

    @Test
    fun `other failures of the close-up are not sent again`() = runTest(dispatcher) {
        var uploads = 0
        val viewModel = viewModel { uploads++; throw ScanException("Can't reach the server") }

        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()

        assertEquals(1, uploads)
        assertEquals("Can't reach the server", viewModel.messages.first().text)
        assertEquals(ScanState.Idle, viewModel.state.value)
    }

    @Test
    fun `an unresolved photo stays with its message until it is closed`() = runTest(dispatcher) {
        val viewModel = viewModel {
            if (it === part) throw ScanException("Nothing", foundNothing = true)
            throw ScanException("No medicine found", statusCode = 422, foundNothing = true)
        }

        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()
        val nothing = viewModel.state.value as ScanState.Unresolved
        assertEquals("No medicine found", nothing.message)
        assertSame(jpeg, nothing.photo.bytes)

        viewModel.scanAgain()
        assertEquals(ScanState.Idle, viewModel.state.value)
    }

    @Test
    fun `an uncertain name stays with the photo it was read from`() = runTest(dispatcher) {
        val viewModel = viewModel { throw ScanException("Could be X or Y", statusCode = 409) }

        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()

        assertEquals(ScanState.Unresolved("Could be X or Y", part), viewModel.state.value)
    }

    @Test
    fun `failures return to idle with a message`() = runTest(dispatcher) {
        val viewModel = viewModel { throw ScanException("No luck") }

        viewModel.scan { jpeg }
        advanceUntilIdle()
        assertEquals("No luck", viewModel.messages.first().text)

        viewModel.scan { throw IOException() }
        advanceUntilIdle()
        assertEquals(
            "Couldn't open that photo",
            viewModel.messages.first().text,
        )

        viewModel.scan { throw PhotoCaptureException(IOException()) }
        advanceUntilIdle()
        assertEquals("Couldn't take the photo", viewModel.messages.first().text)
        assertEquals(ScanState.Idle, viewModel.state.value)
    }

    @Test
    fun `a new address is used from the next scan`() = runTest(dispatcher) {
        val used = mutableListOf<String>()
        val viewModel = ScannerViewModel(
            server,
            { url -> { used += url; result } },
            isReachable = { true },
            io = dispatcher,
        )

        viewModel.scan { jpeg }
        advanceUntilIdle()
        viewModel.scanAgain()
        assertTrue(viewModel.saveAddress("192.168.1.5"))
        viewModel.scan { jpeg }
        advanceUntilIdle()

        assertEquals(listOf("http://built.in:8000", "http://192.168.1.5:8000"), used)
    }

    @Test
    fun `a running scan keeps the old address for both uploads`() = runTest(dispatcher) {
        val used = mutableListOf<String>()
        lateinit var viewModel: ScannerViewModel
        viewModel = ScannerViewModel(
            server,
            { url ->
                {
                    used += url
                    if (it === part) {
                        viewModel.saveAddress("192.168.1.5")
                        throw ScanException("Nothing", foundNothing = true)
                    }
                    result
                }
            },
            isReachable = { true },
            io = dispatcher,
        )

        viewModel.scan(closeUp = { part }) { jpeg }
        advanceUntilIdle()

        assertEquals(List(2) { "http://built.in:8000" }, used)
    }

    @Test
    fun `a saved address is checked, and a bad one is not`() = runTest(dispatcher) {
        val checked = mutableListOf<String>()
        val viewModel = ScannerViewModel(
            server, isReachable = { checked += it; checked.size == 1 }, io = dispatcher,
        )

        assertFalse(viewModel.saveAddress("laptop"))
        assertTrue(viewModel.saveAddress("192.168.1.5"))
        advanceUntilIdle()
        assertEquals("Connected to the server", viewModel.messages.first().text)

        assertTrue(viewModel.saveAddress(""))
        advanceUntilIdle()
        assertEquals(
            "Can't reach the server. Check the address and Wi-Fi",
            viewModel.messages.first().text,
        )
        assertEquals(listOf("http://192.168.1.5:8000", "http://built.in:8000"), checked)
    }
}
