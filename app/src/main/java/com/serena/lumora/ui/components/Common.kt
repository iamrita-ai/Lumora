package com.serena.lumora.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.serena.lumora.ui.theme.BoneDim
import com.serena.lumora.ui.theme.Gold
import com.serena.lumora.ui.theme.Ink
import com.serena.lumora.ui.theme.Line
import com.serena.lumora.ui.theme.LineStrong
import com.serena.lumora.ui.theme.LumoraType

@Composable
fun LumoraLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = LumoraType.label, modifier = modifier)
}

@Composable
fun Pill(
    text: String,
    color: Color = BoneDim,
    filled: Boolean = false,
    small: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) color else Color(0x14F4F1EA))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = if (small) 8.dp else 12.dp, vertical = if (small) 3.dp else 6.dp)
    ) {
        Text(
            text,
            style = LumoraType.micro,
            color = if (filled) Ink else color
        )
    }
}

@Composable
fun EditorialHeader(kicker: String, title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LumoraLabel(kicker)
            Spacer(Modifier.weight(1f))
            trailing?.invoke()
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = LumoraType.display)
        subtitle?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, style = LumoraType.body)
        }
        Spacer(Modifier.height(10.dp))
        Hairline()
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = Line) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
fun EmptyState(title: String, body: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = LumoraType.title, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = LumoraType.body, textAlign = TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            Pill(action, color = Gold, filled = true, onClick = onAction)
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = LumoraType.label, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
}

@Composable
fun DividerSoft() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LineStrong))
}
