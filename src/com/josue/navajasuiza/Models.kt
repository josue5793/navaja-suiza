package com.josue.navajasuiza

data class Salud(
    val internetOk: Boolean?,
    val rxDbm: Double?,
    val txDbm: Double?,
    val uptime: String?,
    val sesionPppoe: String?,
    val errores: String?,
    val modelo: String?
) {
    fun semaforo(): String = when {
        rxDbm == null -> "⚪ Sin dato de fibra"
        rxDbm >= -25.0 -> "🟢 Fibra sana"
        rxDbm >= -28.0 -> "🟡 Fibra justa, vigilar"
        else -> "🔴 Fibra débil, reportar a Telmex"
    }
}

data class Dispositivo(
    val nombre: String,
    val tipo: String,
    val banda: String,
    val ip: String?,
    val activo: Boolean
)

data class Lectura(val salud: Salud, val dispositivos: List<Dispositivo>, val diagnostico: List<String>)

sealed class Resultado {
    data class Ok(val lectura: Lectura) : Resultado()
    data class Error(val mensaje: String, val diagnostico: List<String>) : Resultado()
}

interface ModemAdapter {
    fun leer(host: String, usuario: String, contrasena: String): Resultado
}

fun inferirTipo(nombre: String): String {
    val n = nombre.lowercase()
    return when {
        listOf("tv", "television", "roku", "chromecast", "fire").any { n.contains(it) } -> "Televisión"
        listOf("ipc", "cam", "camera", "icsee").any { n.contains(it) } -> "Cámara IP"
        listOf("deco", "mesh", "extensor", "repeater", "wlan0").any { n.contains(it) } -> "Equipo de red"
        listOf("redmi", "galaxy", "poco", "realme", "zte", "iphone", "moto", "vivo", "honor", "blade").any { n.contains(it) } -> "Teléfono"
        listOf("pc", "laptop", "desktop", "macbook", "imac").any { n.contains(it) } -> "Computadora"
        n.startsWith("unknown") -> "Desconocido"
        else -> "Dispositivo"
    }
}
