package com.chesssnap.scan

import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.BoardRecogniser
import com.chesssnap.recognition.FakeBoardRecogniser
import com.chesssnap.recognition.insetOutline
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.ScriptedBoard
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ScanFlowTest {

    private val scan = Scan(byteArrayOf(1, 2, 3))

    private fun TestScope.flowFor(recogniser: BoardRecogniser) =
        ScanFlow(recogniser = recogniser, dispatcher = UnconfinedTestDispatcher(testScheduler))

    /** A recogniser whose every read is [read], for a test that watches the flow rather than a board. */
    private fun readingWith(read: (Scan) -> RecognitionResult): BoardRecogniser = object : BoardRecogniser {
        override fun recognise(scan: Scan): RecognitionResult = read(scan)
        override fun recognise(scan: Scan, outline: BoardQuad): RecognitionResult = read(scan)
    }

    @Test
    fun `the flow starts out choosing a photo`() {
        assertEquals(ScanState.Choosing, ScanFlow(FakeBoardRecogniser()).state.value)
    }

    @Test
    fun `a Scan goes in and the Recognition result it produced comes out`() = runTest {
        val results = listOf<RecognitionResult>(
            RecognitionResult.NoBoardFound,
            RecognitionResult.UnreadableBoard,
            ScriptedBoard.initialPosition,
        )

        for (result in results) {
            val recogniser = FakeBoardRecogniser(result)
            val flow = flowFor(recogniser)

            flow.onScan(scan)

            assertEquals(ScanState.Read(scan, result), flow.state.value, "$result")
            assertEquals(listOf(scan), recogniser.scans, "$result")
        }
    }

    @Test
    fun `the flow says it is reading the board while the recogniser works`() = runTest {
        lateinit var flow: ScanFlow
        var stateWhileRecognising: ScanState? = null
        val recogniser = readingWith {
            stateWhileRecognising = flow.state.value
            ScriptedBoard.initialPosition
        }
        flow = flowFor(recogniser)

        flow.onScan(scan)

        assertEquals(ScanState.Reading(scan), stateWhileRecognising)
    }

    @Test
    fun `an adjusted outline is the outline the recogniser reads inside`() = runTest {
        val outline = insetOutline(0.1f)
        val recogniser = FakeBoardRecogniser(scriptedInsideOutline = ScriptedBoard.initialPosition)
        val flow = flowFor(recogniser)

        flow.onScan(scan, outline)

        val read = ScriptedBoard.initialPosition.copy(quad = outline)
        assertEquals(ScanState.Read(scan, read), flow.state.value)
        assertEquals(listOf(scan to outline), recogniser.outlines)
    }

    @Test
    fun `the flow says it is reading inside the adjusted outline too`() = runTest {
        val outline = insetOutline(0.1f)
        lateinit var flow: ScanFlow
        var stateWhileRecognising: ScanState? = null
        val recogniser = readingWith { reading ->
            stateWhileRecognising = flow.state.value
            ScriptedBoard.initialPosition
        }
        flow = flowFor(recogniser)

        flow.onScan(scan, outline)

        assertEquals(ScanState.Reading(scan, outline), stateWhileRecognising)
    }

    @Test
    fun `a read inside one outline that a later outline overtook does not land`() = runBlocking {
        // Two adjustments of the same Scan: the second one is what the owner is waiting for, so the
        // first must not land even though both are reads of the same photo (ADR-0013).
        val firstOutline = insetOutline(0.1f)
        val laterOutline = insetOutline(0.2f)
        val firstIsBeingRead = CountDownLatch(1)
        val firstMayFinish = CountDownLatch(1)
        val slowFirstRead = object : BoardRecogniser {
            override fun recognise(scan: Scan): RecognitionResult = error("this read has an outline")
            override fun recognise(scan: Scan, outline: BoardQuad): RecognitionResult {
                if (outline == firstOutline) {
                    firstIsBeingRead.countDown()
                    firstMayFinish.await(5, TimeUnit.SECONDS)
                }
                return ScriptedBoard.initialPosition.copy(quad = outline)
            }
        }
        val flow = ScanFlow(recogniser = slowFirstRead, dispatcher = Dispatchers.Default)

        val overtaken = launch(Dispatchers.Default) { flow.onScan(scan, firstOutline) }
        assertTrue(firstIsBeingRead.await(5, TimeUnit.SECONDS), "the first read never started")
        flow.onScan(scan, laterOutline)
        firstMayFinish.countDown()
        overtaken.join()

        assertEquals(
            ScanState.Read(scan, ScriptedBoard.initialPosition.copy(quad = laterOutline)),
            flow.state.value,
        )
    }

    @Test
    fun `starting again goes back to choosing a photo`() = runTest {
        val flow = flowFor(FakeBoardRecogniser())

        flow.onScan(scan)
        flow.startAgain()

        assertEquals(ScanState.Choosing, flow.state.value)
    }

    @Test
    fun `a read that a later photo overtook does not land`() = runBlocking {
        val first = Scan(byteArrayOf(1))
        val later = Scan(byteArrayOf(2))
        val firstIsBeingRead = CountDownLatch(1)
        val firstMayFinish = CountDownLatch(1)
        val slowFirstRead = readingWith { reading ->
            if (reading == first) {
                firstIsBeingRead.countDown()
                firstMayFinish.await(5, TimeUnit.SECONDS)
            }
            RecognitionResult.NoBoardFound
        }
        val flow = ScanFlow(recogniser = slowFirstRead, dispatcher = Dispatchers.Default)

        // The first read runs on a pool thread, so the test thread can wait for it without starving it.
        val overtaken = launch(Dispatchers.Default) { flow.onScan(first) }
        assertTrue(firstIsBeingRead.await(5, TimeUnit.SECONDS), "the first read never started")
        flow.onScan(later)
        firstMayFinish.countDown()
        overtaken.join()

        assertEquals(ScanState.Read(later, RecognitionResult.NoBoardFound), flow.state.value)
    }
}
