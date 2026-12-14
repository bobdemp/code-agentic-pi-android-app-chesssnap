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

    @Test
    fun `a Scan read inside an outline is answered with that outline on the board`() {
        val outline = insetOutline(0.1f)

        val result = FakeBoardRecogniser(ScriptedBoard.initialPosition).recognise(scan, outline)

        assertEquals(outline, (result as RecognitionResult.BoardRead).quad)
        assertEquals(ScriptedBoard.initialPosition.squares, result.squares)
    }

    @Test
    fun `a fake can be scripted to find a board inside an outline it could not find without one`() {
        val recogniser = FakeBoardRecogniser(
            scripted = RecognitionResult.NoBoardFound,
            scriptedInsideOutline = ScriptedBoard.initialPosition,
        )

        assertEquals(RecognitionResult.NoBoardFound, recogniser.recognise(scan))
        assertEquals(
            ScriptedBoard.initialPosition.copy(quad = wholePhotoOutline),
            recogniser.recognise(scan, wholePhotoOutline),
        )
    }

    @Test
    fun `the fake records the outline each Scan was read inside`() {
        val recogniser = FakeBoardRecogniser()
        val first = Scan(byteArrayOf(1))
        val second = Scan(byteArrayOf(2))
        val outline = insetOutline(0.1f)

        recogniser.recognise(first, outline)
        recogniser.recognise(second, insetOutline(0.2f))

        assertEquals(listOf(first to outline, second to insetOutline(0.2f)), recogniser.outlines)
        assertEquals(listOf(first, second), recogniser.scans)
    }
}
