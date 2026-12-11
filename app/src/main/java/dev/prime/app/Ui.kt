package dev.prime.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object P {
    val Black = Color(0xFF07070A)
    val Line = Color(0x1FFFFFFF)
    val Ghost = Color(0x52FFFFFF)
    val Accent = Color(0xFFFF3B1F)
    val Accent2 = Color(0xFFFF8A3D)
    val Crimson = Color(0xFFB0123A)
    val AccentDeep = Color(0x66B0123A)
    val Text = Color(0xFFFFFFFF)
    val Muted = Color(0x99FFFFFF)
}

// ---------------------------------------------------------------- glass

val GlassShape = RoundedCornerShape(22.dp)

private val glassStroke = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.42f),
    0.35f to Color.White.copy(alpha = 0.10f),
    0.7f to Color.White.copy(alpha = 0.04f),
    1f to Color.White.copy(alpha = 0.20f),
)

private val accentFillBrush = Brush.linearGradient(listOf(P.Accent, P.Accent2))
private val accentStroke = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.05f)))

/** Frosted, translucent panel with a light-catching edge. */
fun Modifier.glass(shape: Shape = GlassShape, strength: Float = 1f): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.13f * strength), Color.White.copy(alpha = 0.045f * strength))
        )
    )
    .border(1.dp, glassStroke, shape)

/** Darker frosted glass, for panels that float over moving content. */
fun Modifier.glassDark(shape: Shape = GlassShape): Modifier = this
    .clip(shape)
    .background(Color(0xD90C0C10))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f))))
    .border(1.dp, glassStroke, shape)

/** Lit glass: the blaze gradient with a glossy top edge. */
fun Modifier.accentGlass(shape: Shape = GlassShape): Modifier = this
    .shadow(18.dp, shape, ambientColor = P.Accent, spotColor = P.Accent)
    .clip(shape)
    .background(accentFillBrush)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), endY = 120f))
    .border(1.dp, accentStroke, shape)

fun Modifier.glassOr(on: Boolean, shape: Shape = GlassShape): Modifier =
    if (on) accentGlass(shape) else glass(shape)

/** Slowly drifting blaze light behind everything. */
@Composable
fun GlowBackground() {
    val t = rememberInfiniteTransition(label = "glow")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(23_000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0f, 1f, infiniteRepeatable(tween(31_000, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(P.Black)
        fun blob(c: Color, alpha: Float, x: Float, y: Float, r: Float) {
            drawCircle(
                Brush.radialGradient(
                    listOf(c.copy(alpha = alpha), c.copy(alpha = alpha * 0.35f), Color.Transparent),
                    center = Offset(x, y), radius = r,
                ),
                radius = r, center = Offset(x, y),
            )
        }
        blob(P.Accent, 0.55f, w * (0.10f + 0.35f * a), h * (0.08f + 0.10f * b), w * 0.95f)
        blob(P.Crimson, 0.60f, w * (1.00f - 0.40f * b), h * (0.48f + 0.12f * a), w * 0.85f)
        blob(P.Accent2, 0.32f, w * (0.20f + 0.30f * b), h * (0.92f - 0.08f * a), w * 0.90f)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))))
    }
}

@Composable
fun Dot(size: Int, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size.dp)
            .shadow((size).dp, CircleShape, ambientColor = P.Accent, spotColor = P.Accent)
            .clip(CircleShape)
            .background(accentFillBrush)
    )
}

@Composable
fun PrimeTheme(glow: Boolean = true, content: @Composable () -> Unit) {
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
        if (glow) {
            Box(Modifier.fillMaxSize()) {
                GlowBackground()
                content()
            }
        } else content()
    }
}

@Composable
fun Gap(h: Int) = Spacer(Modifier.height(h.dp))

@Composable
fun HGap(w: Int) = Spacer(Modifier.width(w.dp))

@Composable
fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = P.Muted) {
    Text(
        text.uppercase(),
        modifier = modifier,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 2.sp,
    )
}

@Composable
fun Headline(text: String, size: TextUnit = 32.sp, color: Color = P.Text, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        color = color,
        fontSize = size,
        fontWeight = FontWeight.Black,
        lineHeight = size * 1.05f,
        letterSpacing = (-0.5).sp,
    )
}

@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val look = when {
        filled && enabled -> Modifier.accentGlass(shape)
        else -> Modifier.glass(shape, if (enabled) 1f else 0.6f)
    }
    val fg = when {
        filled && enabled -> Color.Black
        enabled -> P.Text
        else -> P.Ghost
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .then(look)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), color = fg, fontWeight = FontWeight.Black, fontSize = 15.sp, letterSpacing = 3.sp)
    }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 20.sp,
    singleLine: Boolean = true,
) {
    val shape = RoundedCornerShape(18.dp)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = singleLine,
        textStyle = TextStyle(color = P.Text, fontSize = size, fontWeight = FontWeight.Bold),
        cursorBrush = SolidColor(P.Accent),
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth()
                    .glass(shape, if (value.isEmpty()) 0.8f else 1.2f)
                    .then(if (value.isNotEmpty()) Modifier.border(1.dp, P.Accent.copy(alpha = 0.45f), shape) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                if (value.isEmpty()) {
                    Text(placeholder, color = P.Ghost, fontSize = size, fontWeight = FontWeight.Bold)
                }
                inner()
            }
        },
    )
}

@Composable
fun CheckSquare(checked: Boolean) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(26.dp).glassOr(checked, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Text("✓", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 14.sp)
    }
}

@Composable
fun SquareBtn(t: String, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).glass(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(t, color = P.Text, fontSize = 20.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
fun StepperRow(title: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = P.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        SquareBtn("−", onMinus)
        Text(
            value,
            color = P.Accent,
            fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(80.dp),
        )
        SquareBtn("+", onPlus)
    }
}

@Composable
fun ToggleRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = P.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (sub != null) Text(sub, color = P.Muted, fontSize = 13.sp)
        }
        HGap(12)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = P.Accent,
                checkedBorderColor = P.Accent,
                uncheckedThumbColor = P.Muted,
                uncheckedTrackColor = Color.White.copy(alpha = 0.08f),
                uncheckedBorderColor = Color.White.copy(alpha = 0.25f),
            ),
        )
    }
}
