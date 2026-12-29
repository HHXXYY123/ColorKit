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
import androidx.compose.ui.state.ToggleableState
import io.github.suqi8.coui.kmp.theme.COUIThemeColors
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassCard
import android.content.Context

internal enum class Scheme(val label:String) {
    DEFAULT("默认"), DYNAMIC("系统动态取色"), GREEN("绿色"), RED("红色"), ORANGE("橙色"), YELLOW("黄色"), SEED("自定义主题色");
    fun supports(mode:Mode) = when(this) {
        DEFAULT,DYNAMIC -> true
        SEED -> mode!=Mode.MD3E
        else -> mode==Mode.COUI
    }
}
internal data class Choice(val scheme:Scheme=Scheme.DEFAULT,val seed:Int?=null) {
    fun save(c:Context,mode:Mode) {
        require(scheme.supports(mode) && (scheme!=Scheme.SEED || seed!=null))
        val e=c.getSharedPreferences(SuiteStyle.STORE,0).edit().putString("theme.${mode.name}",scheme.name)
        if(scheme==Scheme.SEED) e.putInt("seed.${mode.name}",requireNotNull(seed)) else e.remove("seed.${mode.name}")
        e.apply()
    }
    companion object {
        fun read(c:Context,mode:Mode):Choice {
            val values=c.getSharedPreferences(SuiteStyle.STORE,0).all
            val scheme=Scheme.entries.firstOrNull { it.name==values["theme.${mode.name}"] && it.supports(mode) } ?: return Choice()
            if(scheme!=Scheme.SEED) return Choice(scheme)
            val seed=values["seed.${mode.name}"] as? Int ?: return Choice()
            return Choice(scheme,seed)
        }
    }
}
internal val LocalMode=staticCompositionLocalOf<Mode> { error("缺少主题") }

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun KitTheme(mode:Mode=SuiteStyle.read(LocalContext.current),
    choice:Choice=Choice.read(LocalContext.current,mode),content:@Composable ()->Unit) {
    val hardware=LocalView.current.isHardwareAccelerated
    val dark=isSystemInDarkTheme()
    val context=LocalContext.current
    val dynamic=choice.scheme==Scheme.DYNAMIC
    CompositionLocalProvider(LocalMode provides mode,
        io.github.suqi8.coui.kmp.squircle.LocalSquircleEnabled provides hardware,
        top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled provides hardware) {
        when(mode) {
            Mode.COUI -> COUITheme(controller=remember(choice) {
                io.github.suqi8.coui.kmp.theme.ThemeController(colorSchemeMode=if(dynamic) io.github.suqi8.coui.kmp.theme.ColorSchemeMode.MonetSystem else io.github.suqi8.coui.kmp.theme.ColorSchemeMode.System,
                    themeColor=when(choice.scheme) {
                        Scheme.SEED -> io.github.suqi8.coui.kmp.theme.COUIThemeColor.fromColor(Color(requireNotNull(choice.seed)))
                        Scheme.GREEN -> COUIThemeColors.Green
                        Scheme.RED -> COUIThemeColors.Red
                        Scheme.ORANGE -> COUIThemeColors.Orange
                        Scheme.YELLOW -> COUIThemeColors.Yellow
                        else -> null
                    })
            },content=content)
            Mode.MIUIX, Mode.OS4 -> MiuixTheme(controller=remember(choice) {
                top.yukonga.miuix.kmp.theme.ThemeController(colorSchemeMode=if(dynamic || choice.scheme==Scheme.SEED)
                    top.yukonga.miuix.kmp.theme.ColorSchemeMode.MonetSystem else top.yukonga.miuix.kmp.theme.ColorSchemeMode.System,
                    keyColor=choice.seed?.let { Color(it) })
            }) {
                if(mode==Mode.OS4) top.yukonga.miuix.kmp.basic.Scaffold(contentWindowInsets=WindowInsets(0)) { content() } else content()
            }
            Mode.MD3E -> androidx.compose.material3.MaterialExpressiveTheme(colorScheme=when {
                dynamic && dark -> androidx.compose.material3.dynamicDarkColorScheme(context)
                dynamic -> androidx.compose.material3.dynamicLightColorScheme(context)
                dark -> androidx.compose.material3.darkColorScheme()
                else -> androidx.compose.material3.expressiveLightColorScheme()
            },content=content)
        }
    }
}

@Composable internal fun KitPage(title:String,scroll:ScrollState=rememberScrollState(),
    back:(()->Unit)?=null,appearance:(()->Unit)?=null,footer:(@Composable ()->Unit)?=null,
    content:@Composable ColumnScope.()->Unit) {
    val mode=LocalMode.current
    val surface=when(mode) {
        Mode.COUI -> COUITheme.colorScheme.backgroundWithCard
        Mode.MD3E -> MaterialTheme.colorScheme.surface
        else -> MiuixTheme.colorScheme.surface
    }
    val nav:@Composable ()->Unit={
        if(back!=null) KitButton("返回",Modifier.semantics {contentDescription="返回 ColorKit 首页"},action=back)
    }
    val end:@Composable RowScope.()->Unit={
        if(appearance!=null) KitButton("外观",Modifier.semantics { contentDescription="外观设置";stateDescription=mode.label },action=appearance)
    }
    val glass=mode==Mode.OS4 && LocalView.current.isHardwareAccelerated
    val layer=if(glass) rememberLayerBackdrop(backgroundColor=surface) else null
    Column(Modifier.fillMaxSize().background(surface).windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
        horizontalAlignment=Alignment.CenterHorizontally) {
        when(mode) {
            Mode.COUI -> io.github.suqi8.coui.kmp.basic.SmallTopAppBar(title=title,navigationIcon=nav,actions=end,defaultWindowInsetsPadding=false)
            Mode.MIUIX -> top.yukonga.miuix.kmp.basic.SmallTopAppBar(title=title,navigationIcon=nav,actions=end,defaultWindowInsetsPadding=false)
            Mode.OS4 -> GlassTopAppBar(title=title,expandable=false,backdrop=layer,navigationIcon=nav,actions=end,defaultWindowInsetsPadding=false)
            Mode.MD3E -> androidx.compose.material3.TopAppBar(title={androidx.compose.material3.Text(title)},navigationIcon=nav,actions=end,windowInsets=WindowInsets(0))
        }
        Column(Modifier.weight(1f).widthIn(max=600.dp).fillMaxWidth()
            .then(if(layer==null) Modifier else Modifier.layerBackdrop(layer)).verticalScroll(scroll)
            .padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
        if(footer!=null) Box(Modifier.widthIn(max=600.dp).fillMaxWidth().padding(8.dp)){footer()}
    }
}
@Composable internal fun KitGroup(content:@Composable ColumnScope.()->Unit) {
    when(LocalMode.current) {
        Mode.COUI -> io.github.suqi8.coui.kmp.basic.Card(modifier=Modifier.fillMaxWidth(),content=content)
        Mode.MIUIX -> top.yukonga.miuix.kmp.basic.Card(modifier=Modifier.fillMaxWidth(),content=content)
        Mode.OS4 -> GlassCard(modifier=Modifier.fillMaxWidth(),content=content)
        Mode.MD3E -> Column(Modifier.fillMaxWidth(),content=content)
    }
}
@Composable internal fun Category(text:String) {
    val m=Modifier.semantics { heading() }
    when(LocalMode.current) {
        Mode.COUI -> io.github.suqi8.coui.kmp.basic.SmallTitle(text,modifier=m)
        Mode.MD3E -> androidx.compose.material3.Text(text,m,style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
        else -> top.yukonga.miuix.kmp.basic.SmallTitle(text,modifier=m)
    }
}
@Composable internal fun KitButton(text:String,modifier:Modifier=Modifier,enabled:Boolean=true,action:()->Unit) {
    val m=modifier.heightIn(min=48.dp)
    when(LocalMode.current) {
        Mode.COUI -> io.github.suqi8.coui.kmp.basic.TextButton(text,action,modifier=m,enabled=enabled)
        Mode.MD3E -> androidx.compose.material3.TextButton(action,modifier=m,enabled=enabled) { androidx.compose.material3.Text(text) }
        else -> top.yukonga.miuix.kmp.basic.TextButton(text,action,modifier=m,enabled=enabled)
    }
}
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable internal fun Entry(title:String?,hint:String?=null,checked:Boolean?=null,enabled:Boolean=true,
    radio:Boolean=false,modifier:Modifier=Modifier,action:(()->Unit)?=null) {
    val mode=LocalMode.current
    val role=when {radio->Role.RadioButton;checked!=null->Role.Switch;else->Role.Button}
    val mod=modifier.heightIn(min=48.dp).semantics(mergeDescendants=true) {
        if(!enabled) disabled()
        if(checked!=null) {
            if(radio) selected=checked else toggleableState=ToggleableState(checked)
        }
    }
    val indicator:@Composable ()->Unit={
        val m=Modifier.clearAndSetSemantics {}
        if(checked!=null) when(mode) {
            Mode.COUI -> if(radio) io.github.suqi8.coui.kmp.basic.RadioButton(checked,null,m,enabled=enabled) else io.github.suqi8.coui.kmp.basic.Switch(checked,null,m,enabled=enabled)
            Mode.MD3E -> if(radio) androidx.compose.material3.RadioButton(checked,null,m,enabled=enabled) else androidx.compose.material3.Switch(checked,null,m,enabled=enabled)
            else -> if(radio) top.yukonga.miuix.kmp.basic.RadioButton(checked,null,m,enabled=enabled) else top.yukonga.miuix.kmp.basic.Switch(checked,null,m,enabled=enabled)
        }
    }
    val trailing:(@Composable RowScope.()->Unit)?=if(checked==null) null else { { indicator() } }
    when(mode) {
        Mode.COUI -> io.github.suqi8.coui.kmp.basic.BasicComponent(title=title,summary=hint,modifier=mod,enabled=enabled,role=role,endActions=trailing,onClick=action)
        Mode.MIUIX,Mode.OS4 -> top.yukonga.miuix.kmp.basic.BasicComponent(title=title,summary=hint,modifier=mod,enabled=enabled,role=role,endActions=trailing,onClick=action)
        Mode.MD3E -> {
            val content:@Composable ()->Unit={androidx.compose.material3.Text(title ?: hint.orEmpty())}
            val summary:(@Composable ()->Unit)?=hint?.takeIf {title!=null}?.let { { androidx.compose.material3.Text(it) } }
            when {
                action==null -> androidx.compose.material3.ListItem(modifier=mod,enabled=enabled,supportingContent=summary,content=content)
                radio -> androidx.compose.material3.ListItem(selected=checked==true,onClick=action,modifier=mod,enabled=enabled,
                    supportingContent=summary,trailingContent=indicator,content=content)
                checked!=null -> androidx.compose.material3.ListItem(checked=checked,onCheckedChange={action()},modifier=mod,enabled=enabled,
                    supportingContent=summary,trailingContent=indicator,content=content)
                else -> androidx.compose.material3.ListItem(onClick=action,modifier=mod,enabled=enabled,supportingContent=summary,content=content)
            }

        }
    }
}

@Composable internal fun KitDialog(title:String,close:()->Unit,positive:String,confirm:()->Unit,
    body:@Composable ColumnScope.()->Unit) {
    val contents:@Composable ()->Unit={
        Column(Modifier.fillMaxWidth().heightIn(max=420.dp).verticalScroll(rememberScrollState()),
            verticalArrangement=Arrangement.spacedBy(8.dp),content=body)
    }
    val buttons:@Composable ()->Unit={
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            KitButton("取消",Modifier.weight(1f),action=close)
            KitButton(positive,Modifier.weight(1f),action=confirm)
        }
    }
    val panel:@Composable ()->Unit={Column { Box(Modifier.weight(1f,fill=false)){ contents() };buttons() }}
    when(LocalMode.current) {
        Mode.COUI -> io.github.suqi8.coui.kmp.window.WindowDialog(true,title=title,onDismissRequest=close,content=panel)
        Mode.MIUIX -> top.yukonga.miuix.kmp.window.WindowDialog(true,title=title,onDismissRequest=close,content=panel)
        Mode.OS4 -> top.yukonga.miuix.kmp.glass.GlassDialog(close,true,null,title=title,renderInRootScaffold=false,content=panel)
        Mode.MD3E -> androidx.compose.material3.AlertDialog(onDismissRequest=close,title={androidx.compose.material3.Text(title)},text=contents,
            confirmButton={KitButton(positive,action=confirm)},dismissButton={KitButton("取消",action=close)})
    }
}
