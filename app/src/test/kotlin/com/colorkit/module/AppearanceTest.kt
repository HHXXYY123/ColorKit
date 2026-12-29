package com.colorkit.module

import android.app.Activity
import android.graphics.Bitmap
import android.view.PixelCopy
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import com.colorkit.module.SuiteStyle.Mode
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35], qualifiers="zh-rCN-w375dp-h812dp-port-mdpi")
class AppearanceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = org.robolectric.RuntimeEnvironment.getApplication()
    private val appearance get() = app.getSharedPreferences(SuiteStyle.STORE,0)
    @Before fun reset() { appearance.edit().clear().commit() }

    private fun home() = Robolectric.buildActivity(HomeActivity::class.java).setup()
    private fun assertHome(mode:Mode) {
        rule.onNodeWithText("ColorKit").assertExists()
        rule.onNodeWithText("界面风格").assertDoesNotExist()
        rule.onNodeWithContentDescription("外观设置").assert(hasStateDescription(mode.label))
            .assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(48f))
    }
    private fun openAppearance() {
        rule.onNodeWithContentDescription("外观设置").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("外观设置").assertExists()
        rule.onNodeWithText("系统与应用").assertDoesNotExist()
        rule.onNodeWithText(SuiteStyle.read(app).label).assertIsSelected()
    }
    private fun select(mode:Mode) {
        openAppearance()
        rule.onNodeWithText(mode.label).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(mode.label).assertIsSelected()
        assertEquals(mode,SuiteStyle.read(app))
        rule.onNodeWithContentDescription("返回 ColorKit 首页").performClick()
        rule.waitForIdle(); assertHome(mode)
    }
    private fun tap(label:String) {
        rule.onNodeWithText(label).performScrollTo().performClick(); rule.waitForIdle()
    }
    @Test fun libraryChoices() {
        appearance.edit().putInt("color.v1.COUI.light.PRIMARY",-1).commit()
        home().use { h ->
            openAppearance()
            rule.onNodeWithText("组件配色").assertDoesNotExist()
            rule.onNodeWithText("默认").assertIsSelected()
            for(mode in Mode.entries) {
                tap(mode.label)
                for(item in Scheme.entries) {
                    val node=rule.onNodeWithText(item.label)
                    if(item.supports(mode)) node.assertExists() else node.assertDoesNotExist()
                }
                tap("系统动态取色");rule.onNodeWithText("系统动态取色").assertIsSelected()
                assertEquals(Choice(Scheme.DYNAMIC),Choice.read(app,mode))
                tap("默认");assertEquals(Choice(),Choice.read(app,mode))
                if(mode==Mode.COUI) {
                    for(item in listOf(Scheme.ORANGE,Scheme.YELLOW,Scheme.RED,Scheme.GREEN)) {
                        tap(item.label);assertEquals(Choice(item),Choice.read(app,mode))
                    }
                }
            }
            tap("COUI");h.recreate();rule.waitForIdle()
            rule.onNodeWithText("绿色").assertIsSelected()
            assertEquals(-1,appearance.getInt("color.v1.COUI.light.PRIMARY",0))
            for(mode in Mode.entries.drop(1)) assertEquals(Choice(),Choice.read(app,mode))
        }
    }
    @Test fun libraryPicker() {
        home().use {
            openAppearance()
            for(mode in listOf(Mode.COUI,Mode.MIUIX,Mode.OS4)) {
                tap(mode.label);tap("自定义主题色")
                rule.onNodeWithTag("library-palette").assertIsDisplayed()
                rule.onNodeWithText("取消").performClick();rule.waitForIdle()
                assertEquals(Choice(),Choice.read(app,mode))
                tap("自定义主题色")
                rule.onNodeWithTag("library-palette").performTouchInput { click(center) };rule.waitForIdle()
                rule.onNodeWithText("应用").performClick();rule.waitForIdle()
                assertEquals(Scheme.SEED,Choice.read(app,mode).scheme)
                assertNotNull(Choice.read(app,mode).seed)
                tap("默认");assertNull(Choice.read(app,mode).seed)
            }
        }
    }
    // 只在测试中向展示层传入可编辑状态。控制器仍离线，不接入框架或 Root。
    @Test fun dialogsAndDisconnect() {
        val prefs=app.getSharedPreferences("ui-only",0)
        prefs.edit().putInt("wifi",ShapeSettings.FOLLOW_MEDIA).commit()
        for(mode in Mode.entries) {
            SuiteStyle.select(app,mode)
            Robolectric.buildActivity(SettingsActivity::class.java).setup().use { c ->
                val activity=c.get()
                val field=SettingsActivity::class.java.getDeclaredField("page").apply { isAccessible=true }
                val page=field.get(activity) as SystemPage
                rule.runOnIdle { page.update(prefs,true,false,false,"测试") }; rule.waitForIdle()
                rule.onNodeWithText("桌面和速览").assertIsNotEnabled()
                tap("WLAN 卡片")
                rule.onNodeWithText("跟随媒体播控（系统原生）").assertIsSelected()
                rule.onNodeWithText("应用数值").performClick();rule.waitForIdle()
                assertEquals(ShapeSettings.FOLLOW_MEDIA,prefs.getInt("wifi",0))
                rule.onNodeWithText("恢复默认").performClick();rule.waitForIdle()
                rule.onNodeWithText("取消").performClick();rule.waitForIdle()
                rule.onNodeWithText("应用并重启界面").performClick();rule.waitForIdle()
                rule.onNodeWithText("应用").assertExists()
                rule.runOnIdle { page.update(prefs,false,false,false,"已断开") };rule.waitForIdle()
                rule.onNodeWithText("应用").assertDoesNotExist()
                rule.onNodeWithText("应用并重启界面").assertIsNotEnabled()
                rule.onNodeWithContentDescription("返回 ColorKit 首页").performClick();rule.waitForIdle()
                assertTrue(activity.isFinishing)
            }
        }
    }
    @Test fun invalidChoices() {
        appearance.edit().putString("theme.COUI","SEED").putString("theme.MIUIX","SEED")
            .putString("theme.OS4","GREEN").putString("theme.MD3E","unknown").commit()
        for(mode in Mode.entries) assertEquals(Choice(),Choice.read(app,mode))
    }
    @Test fun invalidAndAbsent() {
        assertEquals(Mode.COUI,SuiteStyle.read(app))
        appearance.edit().putInt("mode",999).commit(); assertEquals(Mode.COUI,SuiteStyle.read(app))
        appearance.edit().putString("mode","unknown").commit(); assertEquals(Mode.COUI,SuiteStyle.read(app))
    }
    @Test fun changesPersistAndDoNotWriteOtherStores() {
        val stores=listOf("mirror","bridge","compat-v1","radius","sync-runtime-v1").map { app.getSharedPreferences(it,0) }
        stores.forEach { it.edit().putInt("sentinel",-3).commit() }
        val before=stores.map { it.all.toMap() }
        home().use { h ->
            assertHome(Mode.COUI)
            rule.onNodeWithText("ColorKit").assertExists()
            for (mode in listOf(Mode.OS4,Mode.MIUIX,Mode.MD3E,Mode.COUI,Mode.OS4)) {
                select(mode)
                for(label in listOf("大文件夹翻页","大文件夹动画","保留完整文件名"))
                    rule.onNodeWithText(label).assertIsNotEnabled().assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(48f))
                assertEquals(before,stores.map { it.all.toMap() })
            }
            h.recreate(); rule.waitForIdle(); assertHome(Mode.OS4)
        }
        home().use { assertHome(Mode.OS4) }
    }
    @Test fun routeSurvivesRecreationAndSystemBack() {
        home().use { h ->
            openAppearance()
            rule.onNodeWithText(Mode.MD3E.label).performScrollTo().performClick()
            rule.waitForIdle(); h.recreate(); rule.waitForIdle()
            rule.onNodeWithText(Mode.MD3E.label).assertIsSelected()
            rule.runOnIdle { h.get().onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle(); assertHome(Mode.MD3E); assertFalse(h.get().isFinishing)
            openAppearance(); rule.onNodeWithText(Mode.MD3E.label).assertIsSelected()
        }
    }
    @Test @Config(qualifiers="zh-rCN-w320dp-h640dp-port-mdpi") fun narrow() {
        home().use { select(Mode.OS4); rule.onNodeWithText("外观 · 澎湃 OS 4").assertDoesNotExist() }
    }
    private fun pages() {
        for (mode in Mode.entries) {
            home().use { h ->
                select(mode)
                rule.onNodeWithText("保留完整文件名").performScrollTo().assertIsDisplayed()
                for ((label, target) in listOf("系统界面" to SettingsActivity::class.java, "搜狗快贴" to local.kwikpaste.sogou.MainActivity::class.java)) {
                    rule.onNodeWithText(label).performScrollTo().performClick(); rule.waitForIdle()
                    assertEquals(target.name,shadowOf(h.get()).nextStartedActivity.component!!.className)
                }
            }
            Robolectric.buildActivity(SettingsActivity::class.java).setup().use { c ->
                rule.onNodeWithText("系统界面").assertExists()
                rule.onNodeWithText("侧滑悬停").assertExists()
                for(label in listOf("应用并重启界面","悬停呼出侧边栏","桌面和速览","授权桌面和速览作用域")) rule.onNodeWithText(label).assertIsNotEnabled()
                rule.onNodeWithText("授权桌面和速览作用域").assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(52f))
                rule.onNodeWithContentDescription("返回 ColorKit 首页").performClick(); rule.waitForIdle(); assertTrue(c.get().isFinishing)
            }
            Robolectric.buildActivity(local.kwikpaste.sogou.MainActivity::class.java).setup().use { c ->
                rule.onNodeWithText("搜狗 · 快贴同步").assertExists()
                for(label in listOf("生成配对码","双向同步图片")) rule.onNodeWithText(label).assertIsNotEnabled()
                rule.onNodeWithContentDescription("返回 ColorKit 首页").performClick(); rule.waitForIdle(); assertTrue(c.get().isFinishing)
            }
        }
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun renderLight() = renderHome("light")
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers="zh-rCN-w375dp-h812dp-port-night-mdpi") fun renderDark() = renderHome("dark")
    private fun snap(activity:Activity,file:File) {
        rule.waitForIdle()
        rule.runOnIdle {
            val view=activity.window.decorView
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            var result=-1
            PixelCopy.request(activity.window,bitmap,{result=it},Handler(Looper.getMainLooper()))
            shadowOf(Looper.getMainLooper()).idle();assertEquals(PixelCopy.SUCCESS,result)
            file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
    }
    private fun renderHome(prefix:String) {
        val out=File("build/appearance").apply { mkdirs() }
        for (mode in Mode.entries) {
            SuiteStyle.select(app,mode)
            Robolectric.buildActivity(SettingsActivity::class.java).setup().use { c ->
                snap(c.get(),File(out,"$prefix-system-${mode.name}.png"))
                rule.onNodeWithText("说明").performScrollTo().assertIsDisplayed()
            }
            Robolectric.buildActivity(local.kwikpaste.sogou.MainActivity::class.java).setup().use { c ->
                snap(c.get(),File(out,"$prefix-sync-${mode.name}.png"))
                rule.onNodeWithText("双向同步图片").performScrollTo().assertIsDisplayed()
            }
            home().use { h ->
                assertHome(mode)
                for(page in listOf("home","appearance")) {
                    if(page=="appearance") openAppearance()
                    rule.waitForIdle()
                    rule.runOnIdle {
                    val view=h.get().window.decorView
                    require(view.width>0 && view.height>0)
                    println("render $prefix $mode hw=${view.isHardwareAccelerated}")
                    val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                    var result = -1
                    PixelCopy.request(h.get().window,bitmap,{ result=it },Handler(Looper.getMainLooper()))
                    shadowOf(Looper.getMainLooper()).idle()
                    assertEquals(PixelCopy.SUCCESS,result)
                    if(mode==Mode.OS4 && page=="home") {
                        val color=bitmap.getPixel(view.width/2, 86)
                        val lum=android.graphics.Color.luminance(color)
                        if(prefix=="dark") assertTrue("玻璃卡片深色底过亮: $lum",lum<.12f)
                        else assertTrue("玻璃卡片浅色底过暗: $lum",lum>.58f)
                    }
                    File(out,"$prefix-$page-${mode.name}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                    bitmap.recycle()
                    }
                }
            }
        }
    }
    @Test fun portrait() = pages()
    @Test @Config(qualifiers="zh-rCN-w812dp-h375dp-land-night-mdpi") fun landscapeNight() = pages()
}
