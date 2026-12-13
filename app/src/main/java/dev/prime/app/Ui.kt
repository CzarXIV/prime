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
    /** Background: a soft blue-white that lets #02439F read clearly. */
    val Black = Color(0xFFEEF3FA)
    val Line = Color(0x1A0A1A33)
    val Ghost = Color(0x660A1A33)
    val Accent = Color(0xFF02439F)
    val Accent2 = Color(0xFF0B57C4)
    val Crimson = Color(0xFF6FA3EF)
    val AccentDeep = Color(0x5902439F)
    val Text = Color(0xFF0A1A33)
    val Muted = Color(0x990A1A33)
    val OnAccent = Color(0xFFFFFFFF)
}

@Composable
fun Gap(h: Int) = Spacer(Modifier.height(h.dp))

@Composable
fun HGap(w: Int) = Spacer(Modifier.width(w.dp))

@Composable
fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x140A1A33)))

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
        filled && enabled -> P.OnAccent
        enabled -> P.Text
        else -> P.Ghost
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .then(look)
            .press(enabled = enabled, onClick = onClick),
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
        if (checked) Text("✓", color = P.OnAccent, fontWeight = FontWeight.Black, fontSize = 14.sp)
    }
}

@Composable
fun SquareBtn(t: String, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).glass(CircleShape).press(onClick = onClick),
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
        Modifier.fillMaxWidth().press { onChange(!checked) }.padding(vertical = 12.dp),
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
                checkedThumbColor = Color.White,
                checkedTrackColor = P.Accent,
                checkedBorderColor = P.Accent,
                uncheckedThumbColor = P.Muted,
                uncheckedTrackColor = Color(0x0F0A1A33),
                uncheckedBorderColor = Color(0x400A1A33),
            ),
        )
    }
}
