package com.game.nightdelve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.game.nightdelve.core.element.Element

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Palette.surfaceRaised else Palette.surface)
            .border(
                1.dp,
                if (selected) Palette.gold else Palette.border,
                RoundedCornerShape(14.dp),
            )
            .padding(14.dp),
    ) {
        content()
    }
}

@Composable
fun ElementDot(element: Element, size: Int = 8) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(elementColor(element)),
    )
}

@Composable
fun ElementChip(element: Element) {
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(elementColor(element).copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ElementDot(element, 6)
        Text(
            element.displayName().lowercase(),
            color = elementColor(element),
            fontSize = 11.sp,
        )
    }
}

@Composable
fun StatChip(label: String, value: String) {
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Palette.background)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = Palette.muted, fontSize = 10.sp)
        Text(value, color = Palette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun HpBar(fraction: Float, color: Color, height: Int = 12) {
    val safe = fraction.coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height.dp)
            .clip(RoundedCornerShape(height.dp / 2))
            .background(Palette.background),
    ) {
        Box(
            Modifier
                .fillMaxWidth(safe)
                .fillMaxHeight()
                .clip(RoundedCornerShape(height.dp / 2))
                .background(color),
        )
    }
}

@Composable
fun SectionTitle(text: String, hint: String = "") {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text, color = Palette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        if (hint.isNotEmpty()) {
            Text(hint, color = Palette.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
