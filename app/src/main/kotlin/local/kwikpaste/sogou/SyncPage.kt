package local.kwikpaste.sogou

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.colorkit.module.*

class SyncPage {
    private data class State(val paired:Boolean,val peers:String,val code:String?,val candidate:Boolean,
        val detail:String,val busy:Boolean,val ready:Boolean,val sharing:Boolean,val images:Boolean,
        val native:Boolean,val supported:Boolean)
    private var state by mutableStateOf<State?>(null)
    fun update(paired:Boolean,peers:String,code:String?,candidate:Boolean,detail:String,busy:Boolean,ready:Boolean,
               sharing:Boolean,images:Boolean,native:Boolean,supported:Boolean) {
        state=State(paired,peers,code,candidate,detail,busy,ready,sharing,images,native,supported)
    }
    fun attach(a:MainActivity) {
        a.setContent {
            val s=state ?: return@setContent
            val canShare=s.paired && !s.busy && s.ready
            KitTheme {
                KitPage("搜狗 · 快贴同步",back={a.finish()}) {
                    KitGroup {
                        Entry(null,"首次使用合并版需重新配对。文字和图片经微信输入法同步服务传输，请先停用旧模块。")
                        Entry(when { !s.paired -> "尚未配对";s.peers.isEmpty() -> "已配对";else -> "已配对 · ${s.peers}" },s.detail.takeIf {it.isNotEmpty()})
                        if(s.code!=null) Entry(s.code)
                        val full=Modifier.fillMaxWidth()
                        if(!s.paired && s.code==null) KitButton("生成配对码",full,!s.busy && s.ready,a::issue)
                        if(s.candidate) KitButton("确认配对",full,!s.busy && s.ready,a::confirm)
                        if(s.code!=null) KitButton("取消配对",full,!s.busy,a::cancel)
                        else KitButton("刷新连接",full,!s.busy,a::status)
                    }
                    KitGroup {
                        Entry("启用双向同步",checked=s.sharing,enabled=canShare){a.sharing(!s.sharing)}
                        Entry("双向同步图片","默认只同步文字。开启后，新复制的单张 PNG、JPEG 也会通过微信输入法服务传输。",s.images,canShare && s.sharing){a.images(!s.images)}
                        Entry(if(s.native) "搜狗剪贴板" else "系统剪贴板",
                            "搜狗模式下，点键盘上的「复制的图片」打开搜狗原生预览。可用操作取决于当前应用。系统模式下直接同步到系统剪贴板。",
                            s.native,s.ready && (s.supported || s.native)){a.clipboard(!s.native)}
                    }
                }
            }
        }
    }
}
