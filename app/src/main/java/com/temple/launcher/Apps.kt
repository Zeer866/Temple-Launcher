package com.temple.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.Toast

class AppInfo(
    val label: String,
    val pkg: String,
    val intent: Intent,
    val icon: Drawable,
    val isGame: Boolean
)

object Apps {

    @Volatile
    private var cache: List<AppInfo>? = null

    @Volatile
    private var cacheTime = 0L

    @Synchronized
    fun get(ctx: Context): List<AppInfo> {
        val c = cache
        if (c != null && System.currentTimeMillis() - cacheTime < 60_000L) return c
        val fresh = load(ctx.applicationContext)
        cache = fresh
        cacheTime = System.currentTimeMillis()
        return fresh
    }

    /** Carga las apps en un hilo; el callback NO corre en el hilo de la UI. */
    fun loadAsync(ctx: Context, cb: (List<AppInfo>) -> Unit) {
        val app = ctx.applicationContext
        Thread { cb(get(app)) }.start()
    }

    private fun load(ctx: Context): List<AppInfo> {
        val pm = ctx.packageManager
        val seen = HashSet<String>()
        val out = ArrayList<AppInfo>()
        val cats = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        for (cat in cats) {
            val q = Intent(Intent.ACTION_MAIN)
            q.addCategory(cat)
            for (ri in pm.queryIntentActivities(q, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg == ctx.packageName) continue
                if (!seen.add(pkg)) continue
                val launch = pm.getLeanbackLaunchIntentForPackage(pkg)
                    ?: pm.getLaunchIntentForPackage(pkg)
                    ?: continue
                val ai = ri.activityInfo.applicationInfo
                out.add(
                    AppInfo(
                        ri.loadLabel(pm).toString(),
                        pkg,
                        launch,
                        ri.loadIcon(pm),
                        detectGame(ai)
                    )
                )
            }
        }
        return out.sortedBy { it.label.lowercase() }
    }

    @Suppress("DEPRECATION")
    private fun detectGame(ai: ApplicationInfo): Boolean {
        if ((ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0) return true
        return Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME
    }

    private fun readSet(ctx: Context, key: String): MutableSet<String> {
        val s = Theme.prefs(ctx).getStringSet(key, null)
        return if (s == null) HashSet<String>() else HashSet<String>(s)
    }

    fun isGame(ctx: Context, app: AppInfo): Boolean {
        if (readSet(ctx, "games_off").contains(app.pkg)) return false
        if (readSet(ctx, "games_on").contains(app.pkg)) return true
        return app.isGame
    }

    /** Alterna si la app cuenta como juego. Devuelve el nuevo estado. */
    fun toggleGame(ctx: Context, app: AppInfo): Boolean {
        val now = !isGame(ctx, app)
        val on = readSet(ctx, "games_on")
        val off = readSet(ctx, "games_off")
        if (now) {
            on.add(app.pkg)
            off.remove(app.pkg)
        } else {
            off.add(app.pkg)
            on.remove(app.pkg)
        }
        Theme.prefs(ctx).edit().putStringSet("games_on", on).putStringSet("games_off", off).apply()
        return now
    }

    fun recents(ctx: Context): List<String> {
        val raw = Theme.prefs(ctx).getString("recents", "") ?: ""
        return raw.split(",").filter { it.isNotEmpty() }
    }

    private fun pushRecent(ctx: Context, pkg: String) {
        val list = ArrayList<String>(recents(ctx))
        list.remove(pkg)
        list.add(0, pkg)
        val trimmed = list.take(8)
        Theme.prefs(ctx).edit().putString("recents", trimmed.joinToString(",")).apply()
    }

    fun launch(ctx: Context, app: AppInfo) {
        pushRecent(ctx, app.pkg)
        if (isGame(ctx, app) && Theme.prefs(ctx).getBoolean("clean_before_game", true)) {
            SysInfo.cleanRam(ctx)
        }
        try {
            val i = Intent(app.intent)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(ctx, "No se pudo abrir ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }
}
