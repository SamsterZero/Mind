package com.mysteriouszero.mind

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mysteriouszero.mind.core.designsystem.MindSplashScreen
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.editor.ui.SqlWorkspace

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var showSplash by rememberSaveable { mutableStateOf(true) }

            MindTheme {
                Surface(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SqlWorkspace()

                        AnimatedVisibility(
                            visible = showSplash,
                            enter = fadeIn(animationSpec = tween(150)),
                            exit = fadeOut(animationSpec = tween(320)) + scaleOut(
                                targetScale = 1.06f,
                                animationSpec = tween(320),
                            ),
                        ) {
                            MindSplashScreen(
                                onFinished = { showSplash = false },
                            )
                        }
                    }
                }
            }
        }
    }
}
