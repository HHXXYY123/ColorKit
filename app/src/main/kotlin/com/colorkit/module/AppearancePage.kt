package com.colorkit.module

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.colorkit.module.SuiteStyle.Mode
import io.github.suqi8.coui.kmp.theme.COUITheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.testTag

@Composable internal fun AppearancePage(mode:Mode,choice:Choice,scroll:ScrollState,back:()->Unit,
    select:(Mode)->Unit,apply:(Choice)->Unit) {
    var picking by rememberSaveable(mode) { mutableStateOf(false) }
    KitPage("外观设置",scroll,back=back) {
        Category("界面风格")
        Column(Modifier.selectableGroup()) {
            KitGroup { Mode.entries.forEach { item ->
                Entry(item.label,checked=mode==item,radio=true) { if(item!=mode) select(item) }
            } }
        }
        Category("主题配色")
        Column(Modifier.selectableGroup()) {
            KitGroup { Scheme.entries.filter { it.supports(mode) }.forEach { item ->
                Entry(item.label,checked=choice.scheme==item,radio=true) {
                    if(item==Scheme.SEED) picking=true else apply(Choice(item))
                }
            } }
        }
    }
    if(picking && Scheme.SEED.supports(mode)) {
        val initial=choice.seed ?: if(mode==Mode.COUI) COUITheme.colorScheme.primary.toArgb() else MiuixTheme.colorScheme.primary.toArgb()
        var draft by rememberSaveable { mutableIntStateOf(initial) }
        KitDialog("自定义主题色",{picking=false},"应用",{
            apply(Choice(Scheme.SEED,draft)); picking=false
        }) {
            val picker=Modifier.fillMaxWidth().testTag("library-palette")
            if(mode==Mode.COUI) io.github.suqi8.coui.kmp.basic.ColorPalette(Color(draft),{draft=it.toArgb()},picker)
            else top.yukonga.miuix.kmp.basic.ColorPalette(Color(draft),{draft=it.toArgb()},picker)
        }
    }
}
