package com.example

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

// Secuencia ofuscada con XOR 0x5A. Reconstruye "9877889".
private val ENCODED_UNLOCK = intArrayOf(0x63, 0x62, 0x6D, 0x6D, 0x62, 0x62, 0x63)

private fun unlockSequence(): String {
    val k = 0x5A
    val sb = StringBuilder(ENCODED_UNLOCK.size)
    for (b in ENCODED_UNLOCK) sb.append((b xor k).toChar())
    return sb.toString()
}

@Composable
fun CalculatorGate(unlockedContent: @Composable () -> Unit) {
    var unlocked by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        TrialCounter.checkVersionAndReset(context, BuildConfig.VERSION_NAME)
        if (TrialCounter.isExpired(context)) unlocked = false
    }

    if (unlocked) {
        unlockedContent()
        return
    }

    var display by rememberSaveable { mutableStateOf("0") }
    var accumulator by remember { mutableStateOf<Double?>(null) }
    var pendingOp by remember { mutableStateOf<Char?>(null) }
    var startNew by remember { mutableStateOf(false) }
    var seq by remember { mutableStateOf("") }

    fun formatNumber(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "Error"
        return if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format(Locale.US, "%.8f", v).trimEnd('0').trimEnd('.')
    }

    fun applyOp(a: Double, b: Double, op: Char): Double = when (op) {
        '+' -> a + b
        '-' -> a - b
        '*' -> a * b
        '/' -> if (b == 0.0) Double.NaN else a / b
        else -> b
    }

    fun pressDigit(d: String) {
        if (startNew || display == "0") {
            display = if (d == ".") "0." else d
            startNew = false
        } else {
            if (d == "." && display.contains('.')) {
            } else if (display.length < 15) display += d
        }
        seq = (seq + d).takeLast(16)
    }

    fun pressOp(op: Char) {
        val value = display.toDoubleOrNull() ?: 0.0
        val acc = accumulator
        if (acc != null && pendingOp != null && !startNew) {
            val res = applyOp(acc, value, pendingOp!!)
            display = formatNumber(res)
            accumulator = if (res.isNaN() || res.isInfinite()) null else res
        } else accumulator = value
        pendingOp = op
        startNew = true
    }

    fun pressEquals() {
        val value = display.toDoubleOrNull() ?: 0.0
        val acc = accumulator
        val op = pendingOp
        if (acc != null && op != null) {
            val res = applyOp(acc, value, op)
            display = formatNumber(res)
            accumulator = null
            pendingOp = null
            startNew = true
        }
    }

    fun clearAll() {
        display = "0"; accumulator = null; pendingOp = null; startNew = false; seq = ""
    }

    fun backspace() { display = if (display.length > 1) display.dropLast(1) else "0" }
    fun percent() {
        val v = display.toDoubleOrNull() ?: 0.0
        display = formatNumber(v / 100.0); startNew = true
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 2.dp,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(18.dp),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    Text(
                        text = display,
                        fontSize = 46.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val gap = Arrangement.spacedBy(8.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                CalcKey("C", Modifier.weight(1f), { clearAll() }, container = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)
                CalcKey("⌫", Modifier.weight(1f), { backspace() })
                CalcKey("%", Modifier.weight(1f), { percent() })
                CalcKey("÷", Modifier.weight(1f), { pressOp('/') }, container = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                CalcKey("7", Modifier.weight(1f), { pressDigit("7") })
                CalcKey("8", Modifier.weight(1f), { pressDigit("8") })
                CalcKey("9", Modifier.weight(1f), { pressDigit("9") })
                CalcKey("×", Modifier.weight(1f), { pressOp('*') }, container = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                CalcKey("4", Modifier.weight(1f), { pressDigit("4") })
                CalcKey("5", Modifier.weight(1f), { pressDigit("5") })
                CalcKey("6", Modifier.weight(1f), { pressDigit("6") })
                CalcKey("−", Modifier.weight(1f), { pressOp('-') }, container = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                CalcKey(
                    "1",
                    Modifier.weight(1f),
                    { pressDigit("1") },
                    onLongPress10s = {
                        if (!TrialCounter.isExpired(context) && seq.endsWith(unlockSequence())) {
                            seq = ""
                            unlocked = true
                        }
                    },
                )
                CalcKey("2", Modifier.weight(1f), { pressDigit("2") })
                CalcKey("3", Modifier.weight(1f), { pressDigit("3") })
                CalcKey("+", Modifier.weight(1f), { pressOp('+') }, container = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                CalcKey("0", Modifier.weight(2f), { pressDigit("0") })
                CalcKey(".", Modifier.weight(1f), { pressDigit(".") })
                CalcKey("=", Modifier.weight(1f), { pressEquals() }, container = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

@Composable
private fun CalcKey(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongPress10s: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentLong by rememberUpdatedState(onLongPress10s)
    Surface(
        modifier = modifier.height(62.dp).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                val released = withTimeoutOrNull(10_000L) {
                    val up = waitForUpOrCancellation()
                    up != null
                }
                when (released) {
                    null -> currentLong?.invoke()
                    true -> currentOnClick()
                    false -> Unit
                }
            }
        },
        shape = RoundedCornerShape(16.dp),
        color = container,
        contentColor = contentColor,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = label, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
