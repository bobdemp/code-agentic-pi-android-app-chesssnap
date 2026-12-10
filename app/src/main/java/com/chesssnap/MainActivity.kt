package com.chesssnap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chesssnap.ui.CaptureScreen
import com.chesssnap.ui.theme.ChessSnapTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ChessSnapTheme {
                CaptureScreen()
            }
        }
    }
}
