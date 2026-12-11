package dev.prime.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ================================================================= backdrop (real blur)

/**
 * A live, blurred copy of whatever a [BackdropSource] draws. Glass panels draw the part of it
 * that sits behind them, so they show the real background, blurred, as it moves and scrolls.
 */
class Backdrop(val src: GraphicsLayer, val blur: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
    var ready by mutableStateOf(false)
}

@Composable
fun rememberBackdrop(): Backdrop {
    val a = rememberGraphicsLayer()
    val b = rememberGraphicsLayer()
    return remember(a, b) { Backdrop(a, b) }
}

val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }
val LocalPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }
val LocalGlowTime = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

@Composable
fun BackdropSource(bd: Backdrop, modifier: Modifier = Modifier, radius: Dp = 28.dp, content: @Composable () -> Unit) {
    val time = LocalGlowTime.current
    Box(
        modifier
            .onGloballyPositioned { bd.origin = it.positionInRoot(); bd.ready = true }
            .drawWithContent {
                time.value // re-record every frame, so the blur follows the motion exactly
                bd.src.record { this@drawWithContent.drawContent() }
                val r = radius.toPx()
                bd.blur.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                bd.blur.record { drawLayer(bd.src) }
                drawLayer(bd.src)
            }
    ) { content() }
}

/** Draws the blurred backdrop clipped to [shape], lined up with what's really behind this element. */
private fun Modifier.backdropBlur(shape: Shape, vararg layers: Backdrop?): Modifier = composed {
    var pos by remember { mutableStateOf(Offset.Zero) }
    val time = LocalGlowTime.current
    this
        .onGloballyPositioned { pos = it.positionInRoot() }
        .drawBehind {
            val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawBehind)) }
            clipPath(path) {
                for (bd in layers) {
                    if (bd == null || !bd.ready) continue
                    translate(bd.origin.x - pos.x, bd.origin.y - pos.y) { drawLayer(bd.blur) }
                }
                // A soft specular sweep that drifts with the light.
                val t = time.value
                val sx = size.width * (0.5f + 0.6f * sin(t))
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent,
                        0.5f to Color.White.copy(alpha = 0.10f),
                        1f to Color.Transparent,
                        start = Offset(sx - size.width * 0.6f, 0f),
                        end = Offset(sx + size.width * 0.2f, size.height),
                    )
                )
            }
        }
}

// ================================================================= glass

val GlassShape = RoundedCornerShape(22.dp)

private val glassStroke = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.50f),
    0.35f to Color.White.copy(alpha = 0.12f),
    0.7f to Color.White.copy(alpha = 0.05f),
    1f to Color.White.copy(alpha = 0.25f),
)
val accentFillBrush = Brush.linearGradient(listOf(P.Accent, P.Accent2))
private val accentStroke = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.05f)))

/** Springy entrance: rises, overshoots a touch, settles. */
private fun Modifier.blurpIn(from: Float = 0.9f): Modifier = composed {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 230f)) }
    this.graphicsLayer {
        val v = p.value
        alpha = v.coerceIn(0f, 1f)
        translationY = (1f - v) * 34.dp.toPx()
        val sc = from + (1f - from) * v
        scaleX = sc; scaleY = sc
    }
}

/** Frosted glass: real blur of what's behind, a light tint and a light-catching edge. */
fun Modifier.glass(shape: Shape = GlassShape, strength: Float = 1f): Modifier = composed {
    this
        .blurpIn()
        .backdropBlur(shape, LocalBackdrop.current)
        .clip(shape)
        .background(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.16f * strength), Color.White.copy(alpha = 0.05f * strength))
            )
        )
        .border(1.dp, glassStroke, shape)
}

/** Darker glass that floats over the page and blurs both the light and the page scrolling under it. */
fun Modifier.glassDark(shape: Shape = GlassShape): Modifier = composed {
    this
        .backdropBlur(shape, LocalBackdrop.current, LocalPageBackdrop.current)
        .clip(shape)
        .background(Color(0x8C0C0C10))
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.03f))))
        .border(1.dp, glassStroke, shape)
}

/** Lit glass: the blaze gradient with a glossy top. Pops in with a bounce. */
fun Modifier.accentGlass(shape: Shape = GlassShape): Modifier = composed {
    this
        .blurpIn(0.8f)
        .shadow(22.dp, shape, ambientColor = P.Accent, spotColor = P.Accent)
        .clip(shape)
        .background(accentFillBrush)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), endY = 120f))
        .border(1.dp, accentStroke, shape)
}

fun Modifier.glassOr(on: Boolean, shape: Shape = GlassShape): Modifier =
    if (on) accentGlass(shape) else glass(shape)

/** Press: squashes down and springs back. */
fun Modifier.press(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (pressed) 0.92f else 1f,
        spring(dampingRatio = 0.38f, stiffness = 520f),
        label = "press",
    )
    this
        .graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

// ================================================================= the light

private class Spark(val fx: Int, val fy: Int, val px: Float, val py: Float, val r: Float, val c: Color)

private val SPARKS = listOf(
    Spark(1, 2, 0.3f, 1.1f, 14f, Color(0xFFFFC46B)),
    Spark(2, 1, 2.1f, 0.4f, 22f, Color(0xFFFF3B1F)),
    Spark(1, 3, 4.0f, 2.2f, 10f, Color(0xFFFFFFFF)),
    Spark(3, 2, 1.2f, 5.1f, 18f, Color(0xFFFF8A3D)),
    Spark(2, 3, 5.3f, 3.3f, 26f, Color(0xFFFF2D6F)),
    Spark(1, 1, 3.1f, 0.9f, 12f, Color(0xFFFFE2B0)),
    Spark(3, 1, 0.7f, 4.4f, 16f, Color(0xFFFF3B1F)),
    Spark(2, 2, 2.7f, 1.8f, 30f, Color(0xFFB0123A)),
)

@Composable
fun GlowBackground() {
    val time = LocalGlowTime.current
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value
        val w = size.width
        val h = size.height
        drawRect(P.Black)
        fun blob(c: Color, a: Float, x: Float, y: Float, r: Float) {
            drawCircle(
                Brush.radialGradient(
                    0f to c.copy(alpha = a),
                    0.55f to c.copy(alpha = a * 0.8f),
                    1f to Color.Transparent,
                    center = Offset(x, y), radius = r,
                ),
                radius = r, center = Offset(x, y),
            )
        }
        blob(P.Accent, 0.80f, w * (0.5f + 0.42f * sin(t)), h * (0.20f + 0.14f * cos(2 * t)), w * 0.62f)
        blob(P.Crimson, 0.85f, w * (0.5f + 0.48f * cos(t + 1f)), h * (0.56f + 0.20f * sin(t)), w * 0.66f)
        blob(P.Accent2, 0.60f, w * (0.5f + 0.42f * sin(2 * t + 2f)), h * (0.88f + 0.08f * cos(t)), w * 0.56f)
        blob(Color(0xFFFF2D6F), 0.55f, w * (0.5f + 0.46f * sin(t + 3f)), h * (0.10f + 0.30f * (1 + cos(t)) / 2), w * 0.40f)
        blob(Color(0xFFFFC46B), 0.45f, w * (0.5f + 0.36f * cos(3 * t)), h * (0.42f + 0.30f * sin(2 * t)), w * 0.26f)
        for (s in SPARKS) {
            val x = w * (0.5f + 0.45f * sin(s.fx * t + s.px))
            val y = h * (0.5f + 0.45f * cos(s.fy * t + s.py))
            drawCircle(s.c.copy(alpha = 0.9f), radius = s.r.dp.toPx(), center = Offset(x, y))
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f))))
    }
}

@Composable
fun Dot(size: Int, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size.dp)
            .shadow(size.dp, CircleShape, ambientColor = P.Accent, spotColor = P.Accent)
            .clip(CircleShape)
            .background(accentFillBrush)
    )
}

@Composable
fun PrimeTheme(glow: Boolean = true, content: @Composable () -> Unit) {
    val tr = rememberInfiniteTransition(label = "light")
    val time = tr.animateFloat(
        0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(20_000, easing = LinearEasing), RepeatMode.Restart),
        label = "t",
    )
    val bg = rememberBackdrop()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = P.Accent,
            onPrimary = Color.Black,
            background = P.Black,
            onBackground = P.Text,
            surface = P.Black,
            onSurface = P.Text,
        ),
    ) {
        CompositionLocalProvider(LocalGlowTime provides time, LocalBackdrop provides if (glow) bg else null) {
            if (glow) {
                Box(Modifier.fillMaxSize()) {
                    BackdropSource(bg, Modifier.fillMaxSize(), 26.dp) { GlowBackground() }
                    content()
                }
            } else content()
        }
    }
}
