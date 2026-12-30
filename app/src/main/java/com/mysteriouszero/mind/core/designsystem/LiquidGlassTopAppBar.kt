package com.mysteriouszero.mind.core.designsystem

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language
import kotlin.math.roundToInt

@Language("AGSL")
private const val LIQUID_GLASS_BOTTOM_REFRACTION_SHADER = """
uniform shader content;
uniform float2 size;

half4 main(float2 coord) {
    float distFromBottom = size.y - coord.y;
    float rimWidth = min(28.0, size.y * 0.35);
    float edgeT = clamp(1.0 - distFromBottom / rimWidth, 0.0, 1.0);
    float lens = edgeT * edgeT * (3.0 - 2.0 * edgeT);

    float2 sampleCoord = float2(coord.x, clamp(coord.y - lens * 6.0, 0.0, size.y - 1.0));
    float disp = lens * 1.6;
    half rCh = content.eval(float2(coord.x, clamp(sampleCoord.y + disp, 0.0, size.y - 1.0))).r;
    half gCh = content.eval(sampleCoord).g;
    half bCh = content.eval(float2(coord.x, clamp(sampleCoord.y - disp, 0.0, size.y - 1.0))).b;
    half aCh = content.eval(sampleCoord).a;

    return half4(rCh, gCh, bCh, aCh);
}
"""

@Language("AGSL")
private const val LIQUID_GLASS_TOP_REFRACTION_SHADER = """
uniform shader content;
uniform float2 size;

half4 main(float2 coord) {
    float distFromTop = coord.y;
    float rimWidth = min(28.0, size.y * 0.35);
    float edgeT = clamp(1.0 - distFromTop / rimWidth, 0.0, 1.0);
    float lens = edgeT * edgeT * (3.0 - 2.0 * edgeT);

    float2 sampleCoord = float2(coord.x, clamp(coord.y + lens * 6.0, 0.0, size.y - 1.0));
    float disp = lens * 1.6;
    half rCh = content.eval(float2(coord.x, clamp(sampleCoord.y + disp, 0.0, size.y - 1.0))).r;
    half gCh = content.eval(sampleCoord).g;
    half bCh = content.eval(float2(coord.x, clamp(sampleCoord.y - disp, 0.0, size.y - 1.0))).b;
    half aCh = content.eval(sampleCoord).a;

    return half4(rCh, gCh, bCh, aCh);
}
"""

@Language("AGSL")
private const val LIQUID_GLASS_END_REFRACTION_SHADER = """
uniform shader content;
uniform float2 size;

half4 main(float2 coord) {
    float distFromEnd = size.x - coord.x;
    float rimWidth = min(22.0, size.x * 0.35);
    float edgeT = clamp(1.0 - distFromEnd / rimWidth, 0.0, 1.0);
    float lens = edgeT * edgeT * (3.0 - 2.0 * edgeT);

    float2 sampleCoord = float2(clamp(coord.x - lens * 5.0, 0.0, size.x - 1.0), coord.y);
    float disp = lens * 1.4;
    half rCh = content.eval(float2(clamp(sampleCoord.x + disp, 0.0, size.x - 1.0), coord.y)).r;
    half gCh = content.eval(sampleCoord).g;
    half bCh = content.eval(float2(clamp(sampleCoord.x - disp, 0.0, size.x - 1.0), coord.y)).b;
    half aCh = content.eval(sampleCoord).a;

    return half4(rCh, gCh, bCh, aCh);
}
"""

@Language("AGSL")
private const val LIQUID_GLASS_ALL_REFRACTION_SHADER = """
uniform shader content;
uniform float2 size;

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = coord - halfSize;
    float r = min(halfSize.x, halfSize.y) * 0.45;
    float2 q = abs(p) - (halfSize - float2(r));
    float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;

    float rimWidth = min(22.0, min(halfSize.x, halfSize.y) * 0.55);
    float edgeT = clamp(1.0 + dist / rimWidth, 0.0, 1.0);
    float lens = edgeT * edgeT * (3.0 - 2.0 * edgeT);

    float2 dir = length(p) > 0.001 ? normalize(p) : float2(0.0);
    float2 sampleCoord = clamp(coord - dir * (lens * 6.5), float2(0.0), size - float2(1.0));

    float disp = lens * 1.8;
    half rCh = content.eval(clamp(sampleCoord + dir * disp, float2(0.0), size - float2(1.0))).r;
    half gCh = content.eval(sampleCoord).g;
    half bCh = content.eval(clamp(sampleCoord - dir * disp, float2(0.0), size - float2(1.0))).b;
    half aCh = content.eval(sampleCoord).a;

    return half4(rCh, gCh, bCh, aCh);
}
"""

/**
 * Which edge(s) of a [liquidGlassSurface] receive lens refraction and specular highlights.
 */
enum class LiquidGlassEdge {
    TOP,
    BOTTOM,
    END,
    ALL,
}

/**
 * Holds the shared [GraphicsLayer] and root coordinates of the content rendered behind a
 * [liquidGlassSurface] so the surface can blur and refract the live backdrop in real time.
 */
@Stable
class LiquidGlassBackdropState internal constructor(
    internal val graphicsLayer: GraphicsLayer,
) {
    internal var sourcePositionInRoot by mutableStateOf(Offset.Zero)
    internal var hasContent by mutableStateOf(false)
}

/**
 * Creates and remembers a [LiquidGlassBackdropState] for pairing a scrollable/body container
 * with a [LiquidGlassTopAppBar] or [liquidGlassSurface].
 */
@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

/**
 * Records this composable's content into [state] so an overlapping [liquidGlassSurface]
 * can sample, blur, and refract it.
 */
fun Modifier.liquidGlassBackdropSource(state: LiquidGlassBackdropState): Modifier = this
    .onGloballyPositioned { coordinates ->
        state.sourcePositionInRoot = coordinates.positionInRoot()
    }
    .drawWithContent {
        if (size.width >= 1f && size.height >= 1f) {
            val recorded = runCatching {
                state.graphicsLayer.record {
                    this@drawWithContent.drawContent()
                }
            }.isSuccess
            if (recorded) {
                state.hasContent = true
                drawLayer(state.graphicsLayer)
            } else {
                drawContent()
            }
        } else {
            drawContent()
        }
    }

/**
 * Applies a translucent Liquid Glass backdrop (real-time blur on API 31+, AGSL edge refraction
 * on API 33+, translucent tint, top-edge sheen, and specular hairline on [edge]).
 */
fun Modifier.liquidGlassSurface(
    backdropState: LiquidGlassBackdropState?,
    tintColor: Color,
    backdropBaseColor: Color = tintColor.copy(alpha = 1f),
    edge: LiquidGlassEdge = LiquidGlassEdge.BOTTOM,
    shape: Shape = RectangleShape,
    blurRadius: Dp = 20.dp,
    shadowElevation: Dp = 6.dp,
): Modifier = composed {
    val isDark = tintColor.luminance() < 0.5f
    val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val outlineColor = MaterialTheme.colorScheme.outline

    val density = LocalDensity.current
    val blurRadiusPx = with(density) { blurRadius.toPx() }
    val overlayLayer = rememberGraphicsLayer()
    var surfacePositionInRoot by remember { mutableStateOf(Offset.Zero) }
    var surfaceSizePx by remember { mutableStateOf(IntSize.Zero) }

    val glassRenderEffect = remember(blurRadiusPx, surfaceSizePx, edge) {
        if (!supportsBlur || surfaceSizePx.width <= 0 || surfaceSizePx.height <= 0) {
            null
        } else {
            createLiquidGlassRenderEffect(
                blurRadiusPx = blurRadiusPx,
                widthPx = surfaceSizePx.width.toFloat(),
                heightPx = surfaceSizePx.height.toFloat(),
                edge = edge,
            )?.asComposeRenderEffect()
        }
    }

    val tintAlpha = when {
        supportsBlur && backdropState != null -> if (isDark) 0.28f else 0.34f
        else -> if (isDark) 0.84f else 0.88f
    }
    val glassTint = tintColor.copy(alpha = tintAlpha)

    val specularSheen = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = if (isDark) 0.05f else 0.14f),
        0.18f to Color.Transparent,
        1.0f to Color.Transparent,
    )

    val hairlineColor = Color.White.copy(alpha = if (isDark) 0.16f else 0.50f)
    val outlineShadowColor = outlineColor.copy(alpha = if (isDark) 0.22f else 0.14f)

    val specularBorder = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = if (isDark) 0.34f else 0.78f),
        0.5f to Color.White.copy(alpha = if (isDark) 0.12f else 0.28f),
        1.0f to Color.White.copy(alpha = if (isDark) 0.18f else 0.44f),
    )

    this
        .then(
            if (shadowElevation > 0.dp) {
                Modifier.shadow(
                    elevation = shadowElevation,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.14f),
                    spotColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.14f),
                )
            } else {
                Modifier
            },
        )
        .then(if (shape == RectangleShape) Modifier.clipToBounds() else Modifier.clip(shape))
        .onGloballyPositioned { coordinates ->
            surfacePositionInRoot = coordinates.positionInRoot()
            surfaceSizePx = coordinates.size
        }
        .drawBehind {
            if (backdropState != null &&
                backdropState.hasContent &&
                size.width >= 1f &&
                size.height >= 1f
            ) {
                val intSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                if (intSize.width > 0 && intSize.height > 0) {
                    val recorded = runCatching {
                        overlayLayer.record(size = intSize) {
                            drawRect(color = backdropBaseColor.copy(alpha = 1f))
                            translate(
                                left = -(surfacePositionInRoot.x - backdropState.sourcePositionInRoot.x),
                                top = -(surfacePositionInRoot.y - backdropState.sourcePositionInRoot.y),
                            ) {
                                drawLayer(backdropState.graphicsLayer)
                            }
                        }
                    }.isSuccess
                    if (recorded) {
                        overlayLayer.renderEffect = glassRenderEffect
                        drawLayer(overlayLayer)
                    }
                }
            }
            drawRect(color = glassTint)
            if (edge == LiquidGlassEdge.BOTTOM || edge == LiquidGlassEdge.ALL) {
                drawRect(brush = specularSheen)
            }

            val hairlineStroke = 1.dp.toPx()
            when (edge) {
                LiquidGlassEdge.TOP -> {
                    drawLine(
                        color = hairlineColor,
                        start = Offset(0f, hairlineStroke * 0.5f),
                        end = Offset(size.width, hairlineStroke * 0.5f),
                        strokeWidth = hairlineStroke,
                    )
                    drawLine(
                        color = outlineShadowColor,
                        start = Offset(0f, hairlineStroke),
                        end = Offset(size.width, hairlineStroke),
                        strokeWidth = hairlineStroke * 0.5f,
                    )
                }
                LiquidGlassEdge.BOTTOM -> {
                    drawLine(
                        color = hairlineColor,
                        start = Offset(0f, size.height - hairlineStroke),
                        end = Offset(size.width, size.height - hairlineStroke),
                        strokeWidth = hairlineStroke,
                    )
                    drawLine(
                        color = outlineShadowColor,
                        start = Offset(0f, size.height - hairlineStroke * 0.5f),
                        end = Offset(size.width, size.height - hairlineStroke * 0.5f),
                        strokeWidth = hairlineStroke * 0.5f,
                    )
                }
                LiquidGlassEdge.END -> {
                    drawLine(
                        color = hairlineColor,
                        start = Offset(size.width - hairlineStroke, 0f),
                        end = Offset(size.width - hairlineStroke, size.height),
                        strokeWidth = hairlineStroke,
                    )
                    drawLine(
                        color = outlineShadowColor,
                        start = Offset(size.width - hairlineStroke * 0.5f, 0f),
                        end = Offset(size.width - hairlineStroke * 0.5f, size.height),
                        strokeWidth = hairlineStroke * 0.5f,
                    )
                }
                LiquidGlassEdge.ALL -> Unit
            }
        }
        .then(
            if (edge == LiquidGlassEdge.ALL) {
                Modifier.border(width = 1.dp, brush = specularBorder, shape = shape)
            } else {
                Modifier
            },
        )
}

/**
 * An edge-to-edge, full-width Liquid Glass top app bar that extends behind the status bar with
 * real-time backdrop blur (API 31+), AGSL bottom-edge lens refraction & subtle chromatic
 * dispersion (API 33+), specular sheen, and graceful frosted-glass fallback on API 29-30.
 */
@Composable
fun LiquidGlassTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    backdropState: LiquidGlassBackdropState? = null,
    navigationIcon: @Composable (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: (@Composable () -> Unit)? = null,
    expandedHeight: Dp = 56.dp,
    blurRadius: Dp = 20.dp,
) {
    val colorScheme = MaterialTheme.colorScheme
    val mindColors = LocalMindColors.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                backdropState = backdropState,
                tintColor = mindColors.toolbar,
                backdropBaseColor = colorScheme.background,
                edge = LiquidGlassEdge.BOTTOM,
                blurRadius = blurRadius,
                shadowElevation = 6.dp,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = expandedHeight)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface) {
                    if (navigationIcon != null) {
                        navigationIcon()
                        Spacer(Modifier.width(4.dp))
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        CompositionLocalProvider(
                            LocalTextStyle provides MaterialTheme.typography.titleLarge,
                        ) {
                            title()
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                        content = actions,
                    )
                }
            }

            if (bottomContent != null) {
                CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface) {
                    bottomContent()
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun createLiquidGlassRenderEffect(
    blurRadiusPx: Float,
    widthPx: Float,
    heightPx: Float,
    edge: LiquidGlassEdge,
): AndroidRenderEffect? {
    val blur = AndroidRenderEffect.createBlurEffect(
        blurRadiusPx,
        blurRadiusPx,
        Shader.TileMode.CLAMP,
    )
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return blur
    }
    return runCatching {
        val source = when (edge) {
            LiquidGlassEdge.TOP -> LIQUID_GLASS_TOP_REFRACTION_SHADER
            LiquidGlassEdge.BOTTOM -> LIQUID_GLASS_BOTTOM_REFRACTION_SHADER
            LiquidGlassEdge.END -> LIQUID_GLASS_END_REFRACTION_SHADER
            LiquidGlassEdge.ALL -> LIQUID_GLASS_ALL_REFRACTION_SHADER
        }
        val shader = RuntimeShader(source).apply {
            setFloatUniform("size", widthPx, heightPx)
        }
        val refraction = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
        AndroidRenderEffect.createChainEffect(refraction, blur)
    }.getOrDefault(blur)
}
