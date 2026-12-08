package com.temple.launcher

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

object Theme {
    val TEXT = Color.parseColor("#FFFFFF")
    val TEXT_DIM = Color.parseColor("#B8BFD0")
    val PANEL = Color.parseColor("#F0141A2B")
    val CARD = Color.parseColor("#2A3048")
    val CARD_T = Color.parseColor("#B32A3048")
    val CARD_FOCUS = Color.parseColor("#3F486B")
    val TASKBAR = Color.parseColor("#E6141A2B")
    val GOOD = Color.parseColor("#6CCB5F")
    val WARN = Color.parseColor("#FCE100")
    val BAD = Color.parseColor("#FF5E5E")

    val accents: Map<String, String> = linkedMapOf(
        "Azul" to "#4CC2FF",
        "Violeta" to "#B388FF",
        "Verde" to "#6CCB5F",
        "Rojo" to "#FF5E5E",
        "Naranja" to "#FF9F43",
        "Rosa" to "#FF7EB6"
    )

    // nombre, color inicial, color final
    val wallpapers = listOf(
        Triple("Medianoche", "#0B1020", "#1B2B5B"),
        Triple("Aurora", "#06202B", "#0F5E6B"),
        Triple("Atardecer", "#1B0B2E", "#6B2B5E"),
        Triple("Grafito", "#0E0E10", "#2A2A33")
    )

    fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("temple", Context.MODE_PRIVATE)

    fun accent(ctx: Context): Int {
        val name = prefs(ctx).getString("accent", "Azul") ?: "Azul"
        return Color.parseColor(accents[name] ?: "#4CC2FF")
    }

    fun accentDim(ctx: Context): Int = (accent(ctx) and 0x00FFFFFF) or (0x66 shl 24)

    fun wallpaperIndex(ctx: Context): Int =
        prefs(ctx).getInt("wallpaper", 0).coerceIn(0, wallpapers.size - 1)
}
