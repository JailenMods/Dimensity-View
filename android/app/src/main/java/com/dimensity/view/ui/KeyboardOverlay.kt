package com.dimensity.view.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dimensity.view.input.KEYBOARD_FN_ROW
import com.dimensity.view.input.KEYBOARD_MAIN_ROWS
import com.dimensity.view.input.PcKey
import com.dimensity.view.ui.theme.BorderGlass
import com.dimensity.view.ui.theme.CyanAccent
import com.dimensity.view.ui.theme.TextPrimary
import com.dimensity.view.ui.theme.VioletAccent

// 0 = off, 1 = sticky armed (1 key), 2 = locked
@Composable
fun KeyboardOverlay(
    onKeyEvent: (scancode: Int, extended: Boolean, down: Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val modState = remember { mutableStateMapOf<Pair<Int, Boolean>, Int>() }

    DisposableEffect(Unit) {
        onDispose {
            // Release any held sticky/locked modifiers when hiding keyboard
            modState.forEach { (key, st) ->
                if (st > 0) onKeyEvent(key.first, key.second, false)
            }
            modState.clear()
        }
    }

    fun pressKey(key: PcKey) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val id = key.scancode to key.extended
        if (key.isModifier) {
            val cur = modState[id] ?: 0
            val next = (cur + 1) % 3
            modState[id] = next
            if (cur == 0 && next > 0) onKeyEvent(key.scancode, key.extended, true)
            if (next == 0) onKeyEvent(key.scancode, key.extended, false)
        } else {
            onKeyEvent(key.scancode, key.extended, true)
            onKeyEvent(key.scancode, key.extended, false)
            // Auto-release single-shot sticky modifiers
            val toRelease = modState.filterValues { it == 1 }.keys.toList()
            for (m in toRelease) {
                modState[m] = 0
                onKeyEvent(m.first, m.second, false)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xE6090D18))
            .navigationBarsPadding()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Function & nav row (scrollable horizontally for comfortable tapping)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KeyCap(
                label = "✕",
                state = 0,
                modifier = Modifier
                    .height(34.dp)
                    .widthIn(min = 38.dp),
                onClick = onClose
            )
            for (k in KEYBOARD_FN_ROW) {
                KeyCap(
                    label = k.label,
                    state = 0,
                    modifier = Modifier
                        .height(34.dp)
                        .widthIn(min = 40.dp),
                    onClick = { pressKey(k) }
                )
            }
        }

        // Main QWERTY rows
        for (row in KEYBOARD_MAIN_ROWS) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                for (k in row) {
                    val st = if (k.isModifier) (modState[k.scancode to k.extended] ?: 0) else 0
                    KeyCap(
                        label = k.label,
                        state = st,
                        modifier = Modifier
                            .weight(k.weight)
                            .height(38.dp),
                        onClick = { pressKey(k) }
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyCap(
    label: String,
    state: Int,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val bg = when (state) {
        1 -> CyanAccent.copy(alpha = 0.30f)
        2 -> VioletAccent.copy(alpha = 0.42f)
        else -> Color(0xFF1A2236)
    }
    val border = when (state) {
        1 -> CyanAccent
        2 -> VioletAccent
        else -> BorderGlass
    }
    Surface(
        color = bg,
        border = BorderStroke(1.dp, border),
        shape = RoundedCornerShape(6.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
            Text(
                text = label,
                color = if (state > 0) Color.White else TextPrimary,
                fontSize = if (label.length > 3) 10.sp else 12.sp,
                fontWeight = if (state > 0 || label.length > 1) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}
