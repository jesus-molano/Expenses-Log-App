package dev.jesusmolano.expenselog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.jesusmolano.expenselog.core.CoreVersion

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF11110F)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Expense Log ${CoreVersion.VALUE}",
                    color = Color(0xFFECEAE4),
                )
            }
        }
    }
}
