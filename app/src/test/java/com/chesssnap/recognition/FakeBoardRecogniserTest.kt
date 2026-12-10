package com.chesssnap.recognition

import kotlin.test.Test
import kotlin.test.assertEquals

class FakeBoardRecogniserTest {

    private val scan = Scan(byteArrayOf(1, 2, 3))

    @Test
    fun `the fake answers a Scan with the result that was scripted`() {
        val results = listOf<RecognitionResult>(
            RecognitionResult.NoBoardFound,
            RecognitionResult.UnreadableBoard,
            ScriptedBoard.initialPosition,
        )

        for (scripted in results) {
            assertEquals(scripted, FakeBoardRecogniser(scripted).recognise(scan), "$scripted")
        }
    }

    @Test
    fun `the fake records the Scans it was given, in order`() {
        val recogniser = FakeBoardRecogniser(RecognitionResult.NoBoardFound)
        val first = Scan(byteArrayOf(1))
        val second = Scan(byteArrayOf(2))

        recogniser.recognise(first)
        recogniser.recognise(second)

        assertEquals(listOf(first, second), recogniser.scans)
    }

    @Test
    fun `with nothing scripted the fake reads the initial position`() {
        assertEquals(ScriptedBoard.initialPosition, FakeBoardRecogniser().recognise(scan))
    }
}
