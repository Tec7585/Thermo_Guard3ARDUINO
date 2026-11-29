package com.thermoguard.ot

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

class OfflineStorageManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("thermoguard_offline_db", Context.MODE_PRIVATE)
    private val keyCola = "cola_pendientes_json"

    private val _pendientesCount = MutableStateFlow(cargarCola().length())
    val pendientesCount: StateFlow<Int> = _pendientesCount

    private val _estadoSync = MutableStateFlow(
        if (_pendientesCount.value == 0) "Base de datos sincronizada"
        else "${_pendientesCount.value} lecturas guardadas offline"
    )
    val estadoSync: StateFlow<String> = _estadoSync

    // Verifica si el teléfono tiene conexión real a Internet
    fun hayInternet(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val redActiva = cm.activeNetwork ?: return false
        val capacidades = cm.getNetworkCapabilities(redActiva) ?: return false
        return capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // Guarda en Firebase si hay red; si no hay red (o falla), respalda localmente
    fun guardarLectura(temperatura: Double, origen: String, usuario: String) {
        val estadoActual = when {
            temperatura > 4.0 -> "ALERTA_CALOR_ALTO"
            temperatura < 0.0 -> "ALERTA_FRIO_EXTREMO"
            else -> "NORMAL"
        }

        val item = JSONObject().apply {
            put("temperatura", temperatura)
            put("estado", estadoActual)
            put("origen", origen)
            put("usuario", usuario)
            put("hora", System.currentTimeMillis().toString())
        }

        if (hayInternet()) {
            enviarUnoAFirebase(
                item = item,
                onExito = {
                    _estadoSync.value = "Guardado en Firebase ($temperatura °C · $estadoActual)"
                    // Si había pendientes antiguos y volvió la red, los sube automáticamente
                    if (cargarCola().length() > 0) {
                        sincronizarPendientes()
                    }
                },
                onFallo = {
                    encolarLocalmente(item)
                }
            )
        } else {
            encolarLocalmente(item)
        }
    }

    // Sube en orden todos los registros guardados sin conexión
    fun sincronizarPendientes() {
        val cola = cargarCola()
        if (cola.length() == 0) {
            _pendientesCount.value = 0
            _estadoSync.value = "Todo sincronizado con Firebase"
            return
        }

        if (!hayInternet()) {
            _estadoSync.value = "Sin Internet · ${cola.length()} pendientes en caché local"
            return
        }

        _estadoSync.value = "Sincronizando ${cola.length()} registros..."
        val lista = mutableListOf<JSONObject>()
        for (i in 0 until cola.length()) {
            lista.add(cola.getJSONObject(i))
        }
        enviarSecuencial(lista, 0)
    }

    private fun enviarSecuencial(lista: List<JSONObject>, indice: Int) {
        if (indice >= lista.size) {
            guardarCola(JSONArray())
            _pendientesCount.value = 0
            _estadoSync.value = "Sincronización completa (${lista.size} subidos a Firebase)"
            return
        }

        enviarUnoAFirebase(
            item = lista[indice],
            onExito = {
                // Guarda solo lo que aún falta por subir por si se corta a mitad de camino
                val restantes = JSONArray()
                for (j in (indice + 1) until lista.size) {
                    restantes.put(lista[j])
                }
                guardarCola(restantes)
                _pendientesCount.value = restantes.length()
                enviarSecuencial(lista, indice + 1)
            },
            onFallo = {
                _estadoSync.value = "Sincronización pausada · ${_pendientesCount.value} pendientes"
            }
        )
    }

    private fun enviarUnoAFirebase(
        item: JSONObject,
        onExito: () -> Unit,
        onFallo: () -> Unit
    ) {
        val db = FirebaseFirestore.getInstance()
        val datos = hashMapOf(
            "temperatura" to item.getDouble("temperatura"),
            "estado" to item.getString("estado"),
            "origen" to item.getString("origen"),
            "usuario" to item.getString("usuario"),
            "hora" to item.getString("hora")
        )

        db.collection("alertas").add(datos)
            .addOnSuccessListener { onExito() }
            .addOnFailureListener { onFallo() }
    }

    private fun encolarLocalmente(item: JSONObject) {
        val cola = cargarCola()
        cola.put(item)
        guardarCola(cola)
        _pendientesCount.value = cola.length()
        _estadoSync.value = "Modo offline: guardado localmente (${cola.length()} pendientes)"
    }

    private fun cargarCola(): JSONArray {
        val raw = prefs.getString(keyCola, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun guardarCola(array: JSONArray) {
        prefs.edit().putString(keyCola, array.toString()).apply()
    }
}