package com.ab0x.bearing.device

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/** Someone you share a code with. [host] is true on the phone that made the code. */
data class Person(val id: String, val name: String, val code: String, val key: String, val host: Boolean,
    /** Learned when the two phones are held together: signal at one metre, and the difference between the two barometers. */
    val reference: Double? = null, val lift: Double? = null)

enum class SoundUse { OFF, SILENT, AUDIBLE }

class Store(c: Context) {
    private val p = c.getSharedPreferences("bearing", Context.MODE_PRIVATE)
    var people: List<Person>
        get() = runCatching { JSONArray(p.getString("people", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Person(getString("id"), getString("name"), getString("code"), getString("key"), getBoolean("host"), optDouble("ref").takeIf { v -> !v.isNaN() }, optDouble("lift").takeIf { v -> !v.isNaN() }) } } } }.getOrDefault(emptyList())
        set(v) = p.edit().putString("people", JSONArray(v.map { JSONObject().put("id", it.id).put("name", it.name).put("code", it.code).put("key", it.key).put("host", it.host).apply { it.reference?.let { r -> put("ref", r) }; it.lift?.let { r -> put("lift", r) } } }).toString()).apply()
    fun save(x: Person) { people = if (people.any { it.id == x.id }) people.map { if (it.id == x.id) x else it } else people + x }
    fun remove(id: String) { people = people.filter { it.id != id } }

    var myName: String get() = p.getString("me", null) ?: Build.MODEL.take(16); set(v) = p.edit().putString("me", v).apply()
    var online: Boolean get() = p.getBoolean("online", false); set(v) = p.edit().putBoolean("online", v).apply()
    var satellites: Boolean get() = p.getBoolean("sat", true); set(v) = p.edit().putBoolean("sat", v).apply()
    var relay: Boolean get() = p.getBoolean("relay", true); set(v) = p.edit().putBoolean("relay", v).apply()
    var buzz: Boolean get() = p.getBoolean("buzz", true); set(v) = p.edit().putBoolean("buzz", v).apply()
    var sound: SoundUse get() = SoundUse.entries[p.getInt("sound", 1)]; set(v) = p.edit().putInt("sound", v.ordinal).apply()
    var server: String get() = p.getString("server", "") ?: ""; set(v) = p.edit().putString("server", v.trim()).apply()
    /** Changes every start, so the partner knows my step counter began again from zero. */
    fun nextSession(): Int = ((p.getInt("session", 0) + 1) and 3).also { p.edit().putInt("session", it).commit() }
}
