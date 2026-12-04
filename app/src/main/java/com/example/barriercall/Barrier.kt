package com.example.barriercall

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class Barrier(
    val id: Long = System.currentTimeMillis(),
    var name: String,
    var address: String,
    var phone: String,
    // Координаты шлагбаума (0.0 = не заданы)
    var lat: Double = 0.0,
    var lng: Double = 0.0,
    // Расстояние срабатывания, метры
    var triggerMeters: Int = 50,
    // Пауза после срабатывания перед звонком, секунды
    var delaySeconds: Int = 10,
    // Автозвонок при подходе к шлагбауму
    var autoEnabled: Boolean = false
) {
    /** Номер, пригодный для набора: +7 -> 8, удаляем пробелы/декор */
    fun dialable(): String {
        var s = phone.replace(Regex("[^0-9+*#]"), "")
        if (s.startsWith("+7")) s = "8" + s.substring(2)
        return s
    }

    /** Координаты заданы? */
    fun hasCoords(): Boolean = lat != 0.0 || lng != 0.0
}

object BarrierStore {
    private const val KEY = "barriers_json"
    private val gson = Gson()

    fun load(ctx: Context): MutableList<Barrier> {
        val raw = ctx.getSharedPreferences("barrier", Context.MODE_PRIVATE)
            .getString(KEY, "[]") ?: "[]"
        val list = gson.fromJson<MutableList<Barrier>>(raw, object : TypeToken<MutableList<Barrier>>() {}.type)
        return list ?: mutableListOf()
    }

    fun save(ctx: Context, list: List<Barrier>) {
        ctx.getSharedPreferences("barrier", Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(list)).apply()
    }
}
