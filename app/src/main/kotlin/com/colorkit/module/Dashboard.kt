package com.colorkit.module

import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import com.colorkit.module.SuiteStyle.Mode



/** 外观只影响设置界面的组合，不触碰作用域与宿主开关。 */
class Dashboard {
    private var status by mutableStateOf("正在连接 LSPosed…")
    private var detail by mutableStateOf("未连接时仍可切换界面风格")
    private var desktopNote by mutableStateOf("")
    private var fileNote by mutableStateOf("")
    private var desktopOk by mutableStateOf(false)
    private var fileOk by mutableStateOf(false)
    private var desktopEnabled by mutableStateOf(false)
    private var filesEnabled by mutableStateOf(false)
    private var pages by mutableStateOf(false)
    private var motion by mutableStateOf(false)
    private var longName by mutableStateOf(false)

    fun host(pkg:String, ok:Boolean, note:String) {
        if (pkg == Features.FILES) { fileNote=note; fileOk=ok }
        if (pkg == Features.LAUNCHER) { desktopNote=note; desktopOk=ok }
    }
    fun update(title:String, description:String, desktop:Boolean, files:Boolean, p:Boolean, m:Boolean, f:Boolean) {
        status=title; detail=description; desktopEnabled=desktop; filesEnabled=files
        pages=p; motion=m; longName=f
    }
    fun clear(title:String, description:String) = update(title,description,false,false,false,false,false)
    fun canChange(key:String) = when(key) {
        Features.PAGES, Features.MOTION -> desktopOk && desktopEnabled
        Features.LONG_NAME -> fileOk && filesEnabled
        else -> false
    }

    fun attach(activity:HomeActivity) {
        activity.setContent {
            var selected by remember { mutableStateOf(SuiteStyle.read(activity)) }
            val scroll = rememberScrollState()
            var appearance by rememberSaveable { mutableStateOf(false) }
            val appearanceScroll = rememberScrollState()
            var choice by remember { mutableStateOf(Choice.read(activity,selected)) }
            BackHandler(enabled=appearance) { appearance=false }
            KitTheme(selected,choice) {
                if(appearance) {
                    AppearancePage(selected,choice,appearanceScroll,{appearance=false},{ mode ->
                        SuiteStyle.select(activity,mode)
                        selected=mode
                        choice=Choice.read(activity,mode)
                    }) { next ->
                        next.save(activity,selected)
                        choice=next
                    }
                } else KitPage(activity.getString(R.string.app_name),scroll,appearance={appearance=true}) {
                    KitGroup { Entry(status,detail,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) }
                    Category("系统与应用")
                    KitGroup {
                        Entry("系统界面","控制中心圆角、侧滑悬停与智能侧边栏",action=activity::openSystem)
                        Entry("搜狗快贴","电脑配对、剪贴板与图片同步",action=activity::openSync)
                    }
                    Category("系统桌面")
                    KitGroup {
                        Entry("大文件夹翻页","恢复扩展布局的翻页和页码指示",pages,canChange(Features.PAGES)) { activity.save(Features.PAGES,!pages) }
                        Entry("大文件夹动画","修正展开动画和返回时的图标跳动",motion,canChange(Features.MOTION)) { activity.save(Features.MOTION,!motion) }
                        if(desktopNote.isNotEmpty()) Entry(null,desktopNote)
                    }
                    Category("文件管理")
                    KitGroup {
                        Entry("保留完整文件名","保存时不提前截短主文件名，保留后缀",longName,canChange(Features.LONG_NAME)) { activity.save(Features.LONG_NAME,!longName) }
                        if(fileNote.isNotEmpty()) Entry(null,fileNote)
                    }
                }
            }
        }
    }
}
