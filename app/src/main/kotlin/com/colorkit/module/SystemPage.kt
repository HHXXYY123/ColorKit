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
import android.content.SharedPreferences
import androidx.activity.compose.setContent
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.viewinterop.AndroidView

class SystemPage {
    private lateinit var prefs:SharedPreferences
    private var online by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var retry by mutableStateOf(false)
    private var granted by mutableStateOf(false)
    private var revision by mutableIntStateOf(0)
    private var editing by mutableStateOf<Pair<String,String>?>(null)
    private var confirm by mutableStateOf<String?>(null)
    fun update(p:SharedPreferences,connected:Boolean,scope:Boolean,reconnect:Boolean,message:String) {
        if(!connected || !::prefs.isInitialized || prefs!==p) {editing=null;confirm=null}
        prefs=p; online=connected; granted=scope; retry=reconnect; status=message; revision++
    }
    fun attach(a:SettingsActivity) {
        a.setContent { KitTheme { Screen(a,revision) } }
    }
    @Composable private fun Screen(a:SettingsActivity,version:Int) {
        val hold=prefs.getBoolean(SidebarGestureHook.KEY_ENABLED,false)
        val curve=prefs.getInt("curve",1)
        KitPage("系统界面",back={a.finish()},footer={
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                KitButton("应用并重启界面",Modifier.weight(1.6f),online){confirm="应用并重启界面"}
                KitButton("恢复默认",Modifier.weight(1f),online){confirm="恢复默认"}
            }
        }) {
            KitGroup {
                Entry("ColorOS 17 · 控制中心与侧边手势",status,action=if(retry) a::restartSelf else null)
            }
            Category("外观")
            KitGroup {
                Entry("启用自定义圆角","关闭后系统恢复原样",prefs.getBoolean("enabled",false),online){a.toggle("enabled")}
                Category("圆角曲线")
                Column(Modifier.selectableGroup()) {
                    Entry("标准圆角","圆弧",curve==0,online,radio=true){a.number("curve",0)}
                    Entry("连续曲率","系统平滑角",curve==1,online,radio=true){a.number("curve",1)}
                }
            }
            Category("侧滑悬停")
            KitGroup {
                Entry("悬停呼出侧边栏","拖出返回手势并停住，直接打开系统智能侧边栏",hold,online){a.toggle(SidebarGestureHook.KEY_ENABLED)}
                NumberRow(a,"停顿时长",SidebarGestureHook.KEY_DWELL,online && hold,version)
                Entry("桌面和速览","允许在桌面和速览使用侧滑悬停，默认关闭",
                    prefs.getBoolean(DesktopGestureHook.KEY_ENABLED, false),online && hold){a.toggle(DesktopGestureHook.KEY_ENABLED)}
                KitButton(if(granted) "桌面和速览作用域已授权" else "授权桌面和速览作用域",
                    Modifier.fillMaxWidth().padding(vertical=8.dp).heightIn(min=52.dp),online && !granted,a::requestDesktop)
                Entry(null,"需先在系统设置中开启智能侧边栏。使用时请关闭星流、OplusX 中的同类手势，避免重复接管。桌面和速览首次使用需授权作用域并重启对应应用，之后开关即时生效。")
            }
            Category("实时预览 · 按真机比例")
            KitGroup {
                val (fill,alt)=when(LocalMode.current) {
                    Mode.COUI -> COUITheme.colorScheme.primary to COUITheme.colorScheme.labelSecondary
                    Mode.MD3E -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.secondary
                    else -> MiuixTheme.colorScheme.primary to MiuixTheme.colorScheme.onSurfaceVariantSummary
                }
                AndroidView(factory={a.makePreview()},modifier=Modifier.fillMaxWidth().height(248.dp),
                    update={it.refresh(fill.toArgb(),alt.toArgb(),version)})
            }
            Category("统一圆角")
            KitGroup {
                NumberRow(a,"所有未单独设置的控件","radius",online,version)
                Entry("全部跟随媒体播控","一键套用系统原生媒体卡片圆角",ShapeSettings.allFollow(prefs,ShapeSettings.FOLLOW_MEDIA),online){a.follow(ShapeSettings.FOLLOW_MEDIA)}
                Entry("全部跟随通知中心通知","一键套用通知卡片的系统原生圆角",ShapeSettings.allFollow(prefs,ShapeSettings.FOLLOW_NOTIFICATION),online){a.follow(ShapeSettings.FOLLOW_NOTIFICATION)}
            }
            Category("分类微调")
            KitGroup { ShapeSettings.CATEGORIES.forEach { (key,label) -> NumberRow(a,label,key,online,version) } }
            Category("说明")
            KitGroup { Entry(null,"跟随统一 = 用上面的统一值；跟随媒体 / 跟随通知 = 系统原生媒体卡片 / 通知卡片圆角；数值 = 固定 dp，0 为直角。改完点底部按钮重启界面生效。") }
        }
        confirm?.let { title ->
            val restart=title=="应用并重启界面"
            KitDialog(title,{confirm=null},if(restart) "应用" else "恢复",{
                confirm=null
                if(restart) a.restartSystemUi() else a.resetSettings()
            }) {
                Entry(null,if(restart) "需要 Root 权限，将通过超级用户管理器请求授权。仅重启系统界面，状态栏和控制中心会短暂消失后恢复；未授权不会重启。"
                    else "将重置圆角和侧滑手势，不影响桌面文件夹、文件长名与快贴。")
            }
        }
        editing?.let { (key,label) -> NumberDialog(a,key,label) }
    }
    @Composable private fun NumberRow(a:SettingsActivity,label:String,key:String,enabled:Boolean,version:Int) {
        val dwell=key==SidebarGestureHook.KEY_DWELL
        val special=key!="radius" && !dwell
        val raw=remember(key,version) { prefs.getInt(key,if(dwell) 400 else if(special) -1 else 16) }
        fun change(delta:Int) {
            if(dwell) a.number(key,(prefs.getInt(key,400).coerceIn(100,3000)+delta*100).coerceIn(100,3000))
            else a.step(key,special,delta)
        }
        Entry(label,enabled=enabled,action={editing=key to label})
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            KitButton("−",Modifier.weight(1f).semantics {contentDescription="减少$label"},enabled){change(-1)}
            KitButton(if(dwell) "${raw.coerceIn(100,3000)} ms" else a.valueText(raw,key),Modifier.weight(2f),enabled){editing=key to label}
            KitButton("＋",Modifier.weight(1f).semantics {contentDescription="增加$label"},enabled){change(1)}
        }
    }
    @Composable private fun NumberDialog(a:SettingsActivity,key:String,label:String) {
        val dwell=key==SidebarGestureHook.KEY_DWELL
        val min=if(dwell) 100 else 0
        val max=if(dwell) 3000 else 80
        val field=remember(key){TextFieldState()}
        val options=KeyboardOptions(keyboardType=KeyboardType.Number)
        val inputLabel=if(dwell) "100–3000 ms" else "0–80 dp，留空不改"
        fun set(value:Int){editing=null;a.number(key,value)}
        KitDialog(label,{editing=null},"应用数值",{
            val draft=field.text.toString()
            if(draft.isBlank()) editing=null else draft.trim().toIntOrNull()?.let {set(it.coerceIn(min,max))}
                ?: android.widget.Toast.makeText(a,"请输入整数",android.widget.Toast.LENGTH_SHORT).show()
        }) {
            if(!dwell && key!="radius") {
                val raw=prefs.getInt(key,-1)
                listOf("跟随统一" to -1,"跟随媒体播控（系统原生）" to ShapeSettings.FOLLOW_MEDIA,
                    "跟随通知中心通知（系统原生）" to ShapeSettings.FOLLOW_NOTIFICATION).forEach { (name,value) ->
                    Entry(name,checked=raw==value,radio=true){set(value)}
                }
            }
            when(LocalMode.current) {
                Mode.COUI -> io.github.suqi8.coui.kmp.basic.TextField(field,Modifier.fillMaxWidth(),label=inputLabel,keyboardOptions=options,lineLimits=TextFieldLineLimits.SingleLine)
                Mode.MD3E -> androidx.compose.material3.TextField(field,Modifier.fillMaxWidth(),label={androidx.compose.material3.Text(inputLabel)},keyboardOptions=options,lineLimits=TextFieldLineLimits.SingleLine)
                else -> top.yukonga.miuix.kmp.basic.TextField(field,Modifier.fillMaxWidth(),label=inputLabel,keyboardOptions=options,lineLimits=TextFieldLineLimits.SingleLine)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                KitButton("最小 $min",Modifier.weight(1f)){set(min)}
                KitButton("最大 $max",Modifier.weight(1f)){set(max)}
            }
        }
    }
}
