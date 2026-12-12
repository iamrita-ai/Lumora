package com.serena.lumora

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.serena.lumora.ui.AppRoot
import com.serena.lumora.ui.theme.LumoraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LumoraTheme {
                AppRoot()
            }
        }
    }
}
