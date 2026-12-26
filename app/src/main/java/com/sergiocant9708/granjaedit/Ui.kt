package com.sergiocant9708.granjaedit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Leaf = Color(0xFF3E7C3A)
val Wood = Color(0xFF8B5A2B)
val Gold = Color(0xFFF4C542)
val Parchment = Color(0xFFFBF3DC)

@Composable
fun GranjaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Leaf, onPrimary = Color.White, secondary = Wood,
            primaryContainer = Color(0xFFD7EBC9), secondaryContainer = Color(0xFFFFE29A),
            background = Parchment, surface = Parchment, surfaceVariant = Color(0xFFF1E2B8),
            surfaceContainerHighest = Color(0xFFFFFBF0), outline = Color(0xFFB99562)
        ),
        content = content
    )
}

/** Tarjeta con borde de madera para cada grupo de datos. */
@Composable
fun Section(icon: String, title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        border = BorderStroke(2.dp, Color(0xFFD9B77E)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBF0))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("$icon  $title", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Wood)
            content()
        }
    }
}

@Composable
fun Field(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((value, label) in options) FilterChip(selected = value == selected, onClick = { onPick(value) }, label = { Text(label) })
    }
}

@Composable
fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        FilledTonalButton(onClick = onMinus) { Text("−") }
        Text(value, Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.titleMedium)
        FilledTonalButton(onClick = onPlus) { Text("+") }
    }
}

/** Fila de símbolos que se tocan para elegir cuántos; tocar el último lo quita. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Rating(value: Int, max: Int, on: String, off: String, color: Color, what: String, onPick: (Int) -> Unit) {
    FlowRow {
        for (n in 1..max) Box(
            Modifier.size(32.dp).clickable { onPick(if (n == value) n - 1 else n) }
                .semantics { contentDescription = "$n $what" },
            contentAlignment = Alignment.Center
        ) { Text(if (n <= value) on else off, fontSize = 24.sp, color = color) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Swatches(selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((hex, label) in PALETTE) Box(
            Modifier.size(44.dp).clip(CircleShape).background(Color(android.graphics.Color.parseColor(hex)))
                .border(if (hex == selected) 4.dp else 1.dp, if (hex == selected) Gold else Wood, CircleShape)
                .clickable { onPick(hex) }.semantics { contentDescription = label }
        )
    }
}

@Composable
fun Calendar(day: String, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (week in (1..28).chunked(7)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (d in week) {
                val chosen = day == d.toString()
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (chosen) Leaf else Color(0xFFF1E2B8)).clickable { onPick(d.toString()) },
                    contentAlignment = Alignment.Center
                ) { Text("$d", color = if (chosen) Color.White else Color.Black) }
            }
        }
    }
}
