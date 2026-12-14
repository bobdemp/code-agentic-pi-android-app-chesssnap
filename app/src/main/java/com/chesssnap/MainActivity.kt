package com.chesssnap

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
        // The app's one look is dark (ADR-0014), so the system bars always sit on a dark surface and
        // their icons stay light even when the phone is set to a light theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            ChessSnapTheme {
                // One seam, one recogniser (ADR-0005): the real one when this build carries its
                // weights, the fake when it does not (ADR-0010). The screens are told which, so a build
                // without weights says on Confirm that its board is a stand-in rather than a read.
                val appRecogniser = remember { boardRecogniser(applicationContext.assets) }
                ChessSnapApp(
                    recogniser = appRecogniser.recogniser,
                    cameraCapture = rememberCameraCapture(),
                    standInBoard = appRecogniser.standInBoard,
                )
            }
        }
    }
}
