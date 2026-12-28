package com.mysteriouszero.mind

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.editor.ui.SqlWorkspace

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MindTheme {
                Surface(
                    modifier = Modifier.fillMaxSize()
                ) {
                    SqlWorkspace()
                }
            }
        }
    }
}
