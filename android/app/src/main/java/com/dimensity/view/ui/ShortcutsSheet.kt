package com.dimensity.view.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dimensity.view.input.SHORTCUT_PROFILES
import com.dimensity.view.input.ShortcutItem
import com.dimensity.view.ui.theme.BorderGlass
import com.dimensity.view.ui.theme.CyanAccent
import com.dimensity.view.ui.theme.SurfaceCard
import com.dimensity.view.ui.theme.TextMuted
import com.dimensity.view.ui.theme.TextPrimary

@Composable
fun ShortcutsPanel(
    onRunShortcut: (ShortcutItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = remember { SHORTCUT_PROFILES.keys.toList() }
    var activeTab by remember { mutableStateOf(tabs.first()) }
    val items = SHORTCUT_PROFILES[activeTab].orEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xEE0A0E1B), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .navigationBarsPadding()
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tabs.forEach { tab ->
                    val sel = tab == activeTab
                    Surface(
                        color = if (sel) CyanAccent.copy(alpha = 0.2f) else SurfaceCard,
                        border = BorderStroke(1.dp, if (sel) CyanAccent else BorderGlass),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.clickable { activeTab = tab }
                    ) {
                        Text(
                            tab,
                            color = if (sel) CyanAccent else TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            TextButton(onClick = onClose) {
                Text("Cerrar", color = TextMuted)
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 230.dp),
            contentPadding = PaddingValues(2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items) { sc ->
                Surface(
                    color = Color(0xFF161E31),
                    border = BorderStroke(1.dp, BorderGlass),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.clickable { onRunShortcut(sc) }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                        Text(sc.label, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        Text(sc.hint, color = TextMuted, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}
