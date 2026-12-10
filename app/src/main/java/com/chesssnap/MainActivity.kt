package com.chesssnap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import com.chesssnap.recognition.FakeBoardRecogniser
import com.chesssnap.ui.ChessSnapApp
import com.chesssnap.ui.theme.ChessSnapTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ChessSnapTheme {
                ChessSnapApp(
                    // The real recogniser lands behind the same seam in #7; until then every Scan is
                    // answered by the fake, so the gallery route works end to end as it stands.
                    recogniser = remember { FakeBoardRecogniser() },
                )
            }
        }
    }
}
