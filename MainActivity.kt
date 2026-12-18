package com.cute.browser

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

class Grp(val id: Int, var name: String, var color: Int, var collapsed: Boolean = false)
class Tb(val web: WebView) {
    var title = "Новая вкладка"
    var group = -1
}
class Opt(val label: String, val run: () -> Unit)

class MainActivity : Activity() {
    private val tabs = mutableListOf<Tb>()
    private val groups = mutableListOf<Grp>()
    private var cur: Tb? = null
    private var nextGroup = 1
    private var priv = false
    private var desktop = false

    private lateinit var topBar: LinearLayout
    private lateinit var addr: EditText
    private lateinit var progress: ProgressBar
    private lateinit var strip: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var defaultUa: String

    private val pink = Color.parseColor("#FFF0F6")
    private val accent = Color.parseColor("#FF7EB6")
    private val ink = Color.parseColor("#4A3552")
    private val line = Color.parseColor("#F6D6E6")
    private val palette = listOf("#FF7EB6", "#B79CFF", "#4CC9A0", "#FFAE42", "#5AA9FF", "#FF6B6B").map { Color.parseColor(it) }
    private val desktopUa = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    // Простой список трекеров и рекламы. Дополняй сам.
    private val blocked = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagmanager.com", "googletagservices.com", "adservice.google.com", "facebook.net",
        "scorecardresearch.com", "hotjar.com", "hotjar.io", "mixpanel.com", "segment.io", "segment.com",
        "amplitude.com", "criteo.com", "criteo.net", "taboola.com", "outbrain.com", "adnxs.com",
        "rubiconproject.com", "pubmatic.com", "openx.net", "quantserve.com", "chartbeat.com",
        "mc.yandex.ru", "an.yandex.ru", "adfox.ru", "counter.yadro.ru", "top-fwz1.mail.ru",
        "branch.io", "adjust.com", "appsflyer.com", "moatads.com", "adsrvr.org", "bat.bing.com",
        "clarity.ms", "analytics.tiktok.com", "ads.linkedin.com", "snap.licdn.com", "ads-twitter.com",
        "fullstory.com", "mouseflow.com", "crazyegg.com", "ads.yahoo.com", "advertising.com", "smartadserver.com"
    )

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    private fun bg(color: Int, r: Int, stroke: Int = 0, sc: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
        if (stroke > 0) setStroke(dp(stroke), sc)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = pink
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        defaultUa = WebView(this).settings.userAgentString

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pink)
        }
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(pink)
            setPadding(dp(10), dp(8), dp(6), dp(6))
        }
        addr = EditText(this).apply {
            hint = "Поиск или адрес"
            setSingleLine()
            textSize = 15f
            setTextColor(ink)
            background = bg(Color.WHITE, 22, 2, line)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setOnEditorActionListener { v, _, _ ->
                loadInput(v.text.toString())
                hideKb()
                true
            }
        }
        val menuBtn = TextView(this).apply {
            text = "⋮"
            textSize = 26f
            setTextColor(accent)
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { menu() }
        }
        topBar.addView(addr, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(menuBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(accent)
            visibility = View.INVISIBLE
        }
        strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), 0, dp(6), 0)
        }
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        }
        content = FrameLayout(this)

        root.addView(topBar)
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)))
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        newTab(intent?.data?.toString())
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.data?.let { newTab(it.toString()) }
    }

    override fun onDestroy() {
        tabs.forEach { it.web.destroy() }
        super.onDestroy()
    }

    override fun onBackPressed() {
        val t = cur
        if (t == null) { super.onBackPressed(); return }
        when {
            t.web.canGoBack() -> t.web.goBack()
            tabs.size > 1 -> closeTab(t)
            else -> super.onBackPressed()
        }
    }

    // ---------- вкладки ----------

    private fun newTab(url: String?, group: Int = -1) {
        val w = WebView(this)
        val t = Tb(w)
        t.group = group
        setup(w, t)
        tabs.add(t)
        selectTab(t)
        if (url.isNullOrBlank()) startPage(t) else w.loadUrl(norm(url))
    }

    private fun selectTab(t: Tb) {
        cur = t
        groups.firstOrNull { it.id == t.group }?.collapsed = false
        content.removeAllViews()
        (t.web.parent as? ViewGroup)?.removeView(t.web)
        content.addView(t.web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addr.setText(shown(t))
        progress.visibility = View.INVISIBLE
        refreshStrip()
    }

    private fun closeTab(t: Tb) {
        val i = tabs.indexOf(t)
        (t.web.parent as? ViewGroup)?.removeView(t.web)
        t.web.destroy()
        tabs.remove(t)
        cleanGroups()
        if (tabs.isEmpty()) { newTab(null); return }
        if (cur === t) selectTab(tabs[minOf(i, tabs.size - 1)]) else refreshStrip()
    }

    private fun cleanGroups() {
        groups.removeAll { g -> tabs.none { it.group == g.id } }
    }

    private fun shown(t: Tb): String {
        val u = t.web.url ?: ""
        return if (u.startsWith("https://start.local")) "" else u
    }

    private fun currentUrl(): String? {
        val u = cur?.web?.url
        return if (u == null || u.startsWith("https://start.local")) null else u
    }

    // ---------- полоса вкладок и группы ----------

    private fun refreshStrip() {
        strip.removeAllViews()
        val done = HashSet<Int>()
        for (t in tabs) {
            if (t.group < 0) { strip.addView(chip(t)); continue }
            if (!done.add(t.group)) continue
            val g = groups.firstOrNull { it.id == t.group } ?: continue
            strip.addView(groupChip(g))
            if (!g.collapsed) tabs.filter { it.group == g.id }.forEach { strip.addView(chip(it)) }
        }
        strip.addView(TextView(this).apply {
            text = "+"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(accent)
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { newTab(null) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46)))
    }

    private fun chip(t: Tb): View {
        val sel = t === cur
        val g = groups.firstOrNull { it.id == t.group }
        return TextView(this).apply {
            text = t.title.take(16).ifBlank { "Вкладка" }
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(if (sel) Color.WHITE else ink)
            background = bg(if (sel) accent else Color.WHITE, 16, 2, g?.color ?: line)
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply {
                setMargins(dp(3), dp(6), dp(3), dp(6))
            }
            setOnClickListener { selectTab(t) }
            setOnLongClickListener { tabMenu(t); true }
        }
    }

    private fun groupChip(g: Grp): View {
        val n = tabs.count { it.group == g.id }
        return TextView(this).apply {
            text = (if (g.collapsed) "▸ " else "▾ ") + g.name + " ($n)"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = bg(g.color, 16)
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply {
                setMargins(dp(3), dp(6), dp(3), dp(6))
            }
            setOnClickListener { g.collapsed = !g.collapsed; refreshStrip() }
            setOnLongClickListener { groupMenu(g); true }
        }
    }

    private fun tabMenu(t: Tb) {
        val l = mutableListOf<Opt>()
        l.add(Opt("Закрыть вкладку") { closeTab(t) })
        l.add(Opt("В новую группу") {
            val g = Grp(nextGroup++, "Группа", palette[groups.size % palette.size])
            groups.add(g)
            t.group = g.id
            cleanGroups()
            refreshStrip()
            renameGroup(g)
        })
        groups.filter { it.id != t.group }.forEach { g ->
            l.add(Opt("В группу: " + g.name) { t.group = g.id; cleanGroups(); refreshStrip() })
        }
        if (t.group >= 0) l.add(Opt("Убрать из группы") { t.group = -1; cleanGroups(); refreshStrip() })
        choose(l)
    }

    private fun groupMenu(g: Grp) {
        choose(listOf(
            Opt("Переименовать") { renameGroup(g) },
            Opt("Сменить цвет") { g.color = palette[(palette.indexOf(g.color) + 1) % palette.size]; refreshStrip() },
            Opt("Разгруппировать") {
                tabs.filter { it.group == g.id }.forEach { it.group = -1 }
                cleanGroups()
                refreshStrip()
            },
            Opt("Закрыть группу") { tabs.filter { it.group == g.id }.toList().forEach { closeTab(it) } }
        ))
    }

    private fun renameGroup(g: Grp) {
        val et = EditText(this).apply { setText(g.name); setSingleLine(); setSelectAllOnFocus(true) }
        AlertDialog.Builder(this)
            .setTitle("Название группы")
            .setView(et)
            .setPositiveButton("Ок") { _, _ ->
                g.name = et.text.toString().ifBlank { g.name }
                refreshStrip()
            }
            .show()
    }

    private fun choose(l: List<Opt>) {
        AlertDialog.Builder(this)
            .setItems(l.map { it.label }.toTypedArray()) { _, i -> l[i].run() }
            .show()
    }

    // ---------- меню ----------

    private fun menu() {
        val url = currentUrl()
        val marked = url != null && bms().any { it.second == url }
        val l = mutableListOf<Opt>()
        l.add(Opt("Новая вкладка") { newTab(null) })
        if (url != null) l.add(Opt(if (marked) "Убрать из закладок" else "Добавить в закладки") { toggleBookmark(url, marked) })
        l.add(Opt("Закладки") { showBookmarks() })
        l.add(Opt("Приватный режим: " + if (priv) "ВКЛ" else "выкл") { togglePrivate() })
        l.add(Opt("Версия для ПК: " + if (desktop) "ВКЛ" else "выкл") { toggleDesktop() })
        l.add(Opt("Обновить") { cur?.web?.reload() })
        l.add(Opt("Очистить куки, кэш и данные сайтов") { clearData() })
        choose(l)
    }

    private fun togglePrivate() {
        priv = !priv
        applyPrivacy()
        toast(if (priv) "Приватно: куки, кэш и хранилище выключены" else "Приватный режим выключен")
    }

    private fun applyPrivacy() {
        CookieManager.getInstance().setAcceptCookie(!priv)
        tabs.forEach {
            it.web.settings.domStorageEnabled = !priv
            it.web.settings.cacheMode = if (priv) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        }
        topBar.setBackgroundColor(if (priv) Color.parseColor("#B79CFF") else pink)
    }

    private fun toggleDesktop() {
        desktop = !desktop
        tabs.forEach { it.web.settings.userAgentString = if (desktop) desktopUa else defaultUa }
        cur?.web?.reload()
    }

    private fun clearData() {
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        tabs.forEach { it.web.clearCache(true); it.web.clearHistory(); it.web.clearFormData() }
        toast("Всё почищено")
    }

    // ---------- закладки ----------

    private fun bms(): MutableList<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        try {
            val a = JSONArray(getSharedPreferences("b", Context.MODE_PRIVATE).getString("l", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(o.getString("t") to o.getString("u"))
            }
        } catch (e: Exception) { }
        return out
    }

    private fun saveBms(l: List<Pair<String, String>>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("t", it.first).put("u", it.second)) }
        getSharedPreferences("b", Context.MODE_PRIVATE).edit().putString("l", a.toString()).apply()
    }

    private fun toggleBookmark(url: String, marked: Boolean) {
        val l = bms()
        if (marked) l.removeAll { it.second == url } else l.add((cur?.title ?: url) to url)
        saveBms(l)
        toast(if (marked) "Убрано из закладок" else "Добавлено в закладки")
    }

    private fun showBookmarks() {
        val l = bms()
        if (l.isEmpty()) { toast("Закладок пока нет"); return }
        choose(l.map { b -> Opt(b.first.take(40)) { loadInput(b.second) } })
    }

    // ---------- веб ----------

    private fun setup(w: WebView, t: Tb) {
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = !priv
            cacheMode = if (priv) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            userAgentString = if (desktop) desktopUa else defaultUa
            if (Build.VERSION.SDK_INT >= 26) safeBrowsingEnabled = true
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)

        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                return when (u.scheme) {
                    "https" -> false
                    "http" -> { v.loadUrl(u.buildUpon().scheme("https").build().toString()); true }
                    else -> true
                }
            }

            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                val h = r.url.host ?: return null
                if (blocked.any { h == it || h.endsWith(".$it") }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }

            override fun onPageStarted(v: WebView, url: String?, f: android.graphics.Bitmap?) {
                if (t === cur && !addr.hasFocus()) addr.setText(shown(t))
            }
        }

        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) {
                if (t !== cur) return
                progress.progress = p
                progress.visibility = if (p < 100) View.VISIBLE else View.INVISIBLE
            }

            override fun onReceivedTitle(v: WebView, title: String?) {
                t.title = title ?: ""
                refreshStrip()
            }
        }

        w.setDownloadListener { url, ua, cd, mime, _ ->
            try {
                val r = DownloadManager.Request(Uri.parse(url)).apply {
                    setMimeType(mime)
                    addRequestHeader("User-Agent", ua)
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(url, cd, mime))
                }
                (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(r)
                toast("Скачивание началось")
            } catch (e: Exception) {
                toast("Не удалось скачать")
            }
        }
    }

    private fun norm(s0: String): String {
        val s = s0.trim()
        if (s.startsWith("https://")) return s
        if (s.startsWith("http://")) return "https://" + s.removePrefix("http://")
        if (!s.contains(" ") && s.contains(".")) return "https://$s"
        return "https://duckduckgo.com/?q=" + Uri.encode(s)
    }

    private fun loadInput(s: String) {
        if (s.isBlank()) return
        cur?.web?.loadUrl(norm(s))
    }

    private fun hideKb() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(addr.windowToken, 0)
        addr.clearFocus()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")

    private fun startPage(t: Tb) {
        t.title = "Новая вкладка"
        val links = bms().take(8).joinToString("") {
            "<a href=\"" + esc(it.second) + "\">" + esc(it.first.take(14)) + "</a>"
        }
        val html = """<html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>
body{margin:0;padding:48px 20px;background:#fff0f6;font-family:sans-serif;color:#4a3552;text-align:center}
h1{color:#ff7eb6;font-size:30px}form{margin:24px 0}
input{width:100%;box-sizing:border-box;padding:14px 20px;border:3px solid #f6d6e6;border-radius:999px;font-size:16px;outline:none}
a{display:inline-block;margin:6px;padding:10px 16px;background:#e6e0ff;border-radius:18px;color:#4a3552;text-decoration:none;font-weight:700}
p{opacity:.6;font-size:13px;margin-top:30px}</style></head><body>
<h1>Мой браузер ✨</h1>
<form action="https://duckduckgo.com/" method="get"><input name="q" placeholder="Искать в DuckDuckGo" autocomplete="off"></form>
$links
<p>Трекеры режутся, сторонние куки выключены, только HTTPS.</p></body></html>"""
        t.web.loadDataWithBaseURL("https://start.local/", html, "text/html", "utf-8", null)
    }
}
