package com.estudio.focus.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Test

/**
 * Preferencias de mentira: un mapa en memoria con el mismo contrato que el del telefono.
 * Alcanza para lo que hace Store: leer y escribir un JSON por clave.
 */
class PrefsFake : SharedPreferences {

    val map = HashMap<String, String>()

    override fun getAll(): MutableMap<String, *> = HashMap(map)

    override fun getString(key: String?, defValue: String?): String? = map[key ?: ""] ?: defValue

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues

    override fun getInt(key: String?, defValue: Int): Int = map[key ?: ""]?.toIntOrNull() ?: defValue

    override fun getLong(key: String?, defValue: Long): Long = map[key ?: ""]?.toLongOrNull() ?: defValue

    override fun getFloat(key: String?, defValue: Float): Float = map[key ?: ""]?.toFloatOrNull() ?: defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        map[key ?: ""]?.toBooleanStrictOrNull() ?: defValue

    override fun contains(key: String?): Boolean = map.containsKey(key ?: "")

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {
    }

    inner class Editor : SharedPreferences.Editor {

        private val cambios = HashMap<String, String?>()
        private var limpiar = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor {
            cambios[key ?: ""] = value
            return this
        }

        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
            cambios[key ?: ""] = value.toString()
            return this
        }

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
            cambios[key ?: ""] = value.toString()
            return this
        }

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
            cambios[key ?: ""] = value.toString()
            return this
        }

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
            cambios[key ?: ""] = value.toString()
            return this
        }

        override fun remove(key: String?): SharedPreferences.Editor {
            cambios[key ?: ""] = null
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            limpiar = true
            return this
        }

        override fun commit(): Boolean {
            aplicar()
            return true
        }

        override fun apply() = aplicar()

        private fun aplicar() {
            if (limpiar) map.clear()
            for ((k, v) in cambios) {
                if (v == null) map.remove(k) else map[k] = v
            }
            cambios.clear()
            limpiar = false
        }
    }
}

/** Contexto de mentira: lo unico que tiene que hacer es entregar las preferencias. */
class CtxFake(private val prefs: SharedPreferences) : ContextWrapper(null) {
    override fun getApplicationContext(): Context = this
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
}

/**
 * Corre el arnes de U1 contra el modelo y la migracion ya integrados en el arbol.
 * Si alguna comprobacion falla, el arnes lanza AssertionError con la cuenta.
 */
class U1Test {

    @Test
    fun u1() {
        val prefs = PrefsFake()
        correrU1(prefs, CtxFake(prefs))
    }
}
