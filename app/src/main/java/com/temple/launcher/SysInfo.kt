package com.temple.launcher

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Environment
import android.os.StatFs
import android.view.Display
import android.view.WindowManager
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale

object SysInfo {

    class Mem(val total: Long, val avail: Long) {
        val used: Long get() = total - avail
        val usedFrac: Float get() = if (total > 0) used.toFloat() / total.toFloat() else 0f
    }

    fun memory(ctx: Context): Mem {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return Mem(mi.totalMem, mi.availMem)
    }

    /** Devuelve (total, libre) del almacenamiento interno. */
    fun storage(): Pair<Long, Long> {
        val s = StatFs(Environment.getDataDirectory().path)
        return Pair(s.totalBytes, s.availableBytes)
    }

    fun fmt(bytes: Long): String {
        val gb = bytes / 1073741824.0
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.1f GB", gb)
        } else {
            String.format(Locale.US, "%d MB", bytes / 1048576L)
        }
    }

    fun network(ctx: Context): String {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return "Sin conexión"
        val caps = cm.getNetworkCapabilities(net) ?: return "Sin conexión"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos móviles"
            else -> "Conectado"
        }
    }

    @Suppress("DEPRECATION")
    fun display(ctx: Context): Display {
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return wm.defaultDisplay
    }

    /** Mide la latencia TCP (promedio de 3 intentos). Devuelve -1 si no responde. */
    fun ping(host: String, port: Int, onResult: (Long) -> Unit) {
        Thread {
            var total = 0L
            var ok = 0
            for (i in 1..3) {
                val t0 = System.nanoTime()
                try {
                    val s = Socket()
                    s.connect(InetSocketAddress(host, port), 2500)
                    s.close()
                    total += (System.nanoTime() - t0) / 1_000_000L
                    ok++
                } catch (e: Exception) {
                    // sin respuesta en este intento
                }
            }
            onResult(if (ok > 0) total / ok else -1L)
        }.start()
    }

    /** Cierra procesos en segundo plano de las demás apps. */
    fun cleanRam(ctx: Context) {
        val app = ctx.applicationContext
        Thread {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            for (a in Apps.get(app)) {
                try {
                    am.killBackgroundProcesses(a.pkg)
                } catch (e: Exception) {
                    // ignorar apps que no se pueden cerrar
                }
            }
        }.start()
    }
}
