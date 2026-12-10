package com.chesssnap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.chesssnap.camera.rememberCameraCapture
import com.chesssnap.recognition.boardRecogniser
import com.chesssnap.ui.ChessSnapApp
import com.chesssnap.ui.theme.ChessSnapTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ChessSnapTheme {
                ChessSnapApp(
                    // One seam, one recogniser (ADR-0005): the real one when this build carries its
                    // weights, the fake when it does not. Nothing above it knows which (ADR-0010).
                    recogniser = remember { boardRecogniser(applicationContext.assets) },
                    cameraCapture = rememberCameraCapture(),
                )
            }
        }
    }
}
