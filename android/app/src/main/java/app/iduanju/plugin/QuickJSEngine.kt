package app.iduanju.plugin

import app.iduanju.core.plugin.PluginEngine
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.JSObject
import com.whl.quickjs.wrapper.QuickJSContext

/** QuickJS (wang.harlon.quickjs wrapper-android) behind the idj1 [PluginEngine] contract. Thread-confined to the plugin thread. */
class QuickJSEngine : PluginEngine {
    private val ctx: QuickJSContext

    init {
        synchronized(QuickJSEngine::class.java) { if (!loaded) { QuickJSLoader.init(); loaded = true } }
        ctx = QuickJSContext.create()
            // 接管 QuickJS 内置 console.js：否则脚本调用 console.log 会因未设置 stdout 抛 QuickJSException。
            ctx.setConsole(object : QuickJSContext.Console {
                private fun msg(a: Array<out String>): String = a.joinToString(" ").take(500)
                override fun log(s: String) { runCatching { android.util.Log.d("QuickJSSandbox", s.take(500)) } }
                override fun info(s: String) { runCatching { android.util.Log.d("QuickJSSandbox", s.take(500)) } }
                override fun warn(s: String) { runCatching { android.util.Log.w("QuickJSSandbox", s.take(500)) } }
                override fun error(s: String) { runCatching { android.util.Log.w("QuickJSSandbox", s.take(500)) } }
            })
        ctx.setMemoryLimit(64 * 1024 * 1024)
        ctx.setMaxStackSize(1024 * 1024)
    }

    override fun install(hostRaw: (String, String) -> String?) {
        // QuickJSContext caches and owns `globalObject` for its lifetime (released in `ctx.destroy()`).
        // Never call `release()` on `globalObject`, or the next QuickJS GC sweep frees it and aborts under Scudo.
        ctx.globalObject.setProperty("__hostRaw", JSCallFunction { args -> hostRaw(args.getOrNull(0)?.toString() ?: "", args.getOrNull(1)?.toString() ?: "null") })
    }

    override fun eval(src: String, name: String): Any? {
        val r = ctx.evaluate(src, name)
        return if (r is JSObject) { val s = r.toString(); r.release(); s } else r
    }

    override fun close() { runCatching { ctx.destroy() } }

    companion object { @Volatile private var loaded = false }
}
