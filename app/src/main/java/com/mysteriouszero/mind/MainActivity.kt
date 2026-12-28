package com.mysteriouszero.mind

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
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
import androidx.core.animation.doOnEnd
import com.mysteriouszero.mind.core.designsystem.MindSplashScreen
import com.mysteriouszero.mind.core.designsystem.MindTheme
import com.mysteriouszero.mind.feature.editor.ui.SqlWorkspace

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                val iconView = splashScreenView.iconView
                val fadeOut = ObjectAnimator.ofFloat(splashScreenView, View.ALPHA, 1f, 0f).apply {
                    duration = 380L
                    startDelay = 120L
                    interpolator = AccelerateDecelerateInterpolator()
                }
                val animators = mutableListOf<android.animation.Animator>(fadeOut)
                if (iconView != null) {
                    val scaleX = ObjectAnimator.ofFloat(iconView, View.SCALE_X, 1f, 1.15f).apply {
                        duration = 380L
                        interpolator = OvershootInterpolator(1.4f)
                    }
                    val scaleY = ObjectAnimator.ofFloat(iconView, View.SCALE_Y, 1f, 1.15f).apply {
                        duration = 380L
                        interpolator = OvershootInterpolator(1.4f)
                    }
                    animators.add(scaleX)
                    animators.add(scaleY)
                }
                AnimatorSet().apply {
                    playTogether(animators)
                    doOnEnd { splashScreenView.remove() }
                    start()
                }
            }
        }

        setContent {
            val needsComposeSplash = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            var showSplash by rememberSaveable { mutableStateOf(needsComposeSplash) }

            MindTheme {
                Surface(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SqlWorkspace()

                        if (needsComposeSplash) {
                            AnimatedVisibility(
                                visible = showSplash,
                                enter = fadeIn(animationSpec = tween(150)),
                                exit = fadeOut(animationSpec = tween(320)) + scaleOut(
                                    targetScale = 1.08f,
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
}
