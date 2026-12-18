package com.josue.navajasuiza

/** Parseo tolerante del HTML del panel Nokia G-1425G-A. Solo lectura. */
object Parser {

    fun textoPlano(html: String): String = html
        .replace(Regex("(?is)<script.*?</script>"), " ")
        .replace(Regex("(?is)<style.*?</style>"), " ")
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(tr|p|div|li|h\\d)>"), "\n")
        .replace(Regex("(?i)</t[dh]>"), " | ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("[ \\t]+"), " ")
        .lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    private fun numeroCerca(texto: String, etiquetas: List<String>): Double? {
        for (et in etiquetas) {
            val i = texto.lowercase().indexOf(et.lowercase())
            if (i >= 0) {
                val ventana = texto.substring(i, minOf(texto.length, i + 160))
                val m = Regex("(-?\\d+[.,]\\d+|-?\\d+)\\s*dBm", RegexOption.IGNORE_CASE).find(ventana)
                    ?: Regex("(-\\d+[.,]\\d+)").find(ventana)
                if (m != null) return m.groupValues[1].replace(',', '.').toDoubleOrNull()
            }
        }
        return null
    }

    private fun valorTras(texto: String, etiquetas: List<String>): String? {
        for (et in etiquetas) {
            for (linea in texto.lines()) {
                if (linea.lowercase().contains(et.lowercase())) {
                    val resto = linea.substringAfter(et, "").trim(' ', '|', ':', '\t')
                    val limpio = resto.substringBefore("|").trim()
                    if (limpio.isNotEmpty() && limpio.length < 80) return limpio
                    val partes = linea.split("|").map { it.trim() }.filter { it.isNotEmpty() }
                    val idx = partes.indexOfFirst { it.lowercase().contains(et.lowercase()) }
                    if (idx >= 0 && idx + 1 < partes.size) return partes[idx + 1]
                }
            }
        }
        return null
    }

    fun salud(htmls: List<String>): Salud {
        val texto = htmls.joinToString("\n") { textoPlano(it) }
        val bajo = texto.lowercase()
        val internet = when {
            listOf("conectado", "connected", "ningún error", "ningun error").any { bajo.contains(it) } -> true
            listOf("desconectado", "disconnected", "sin conexión", "sin conexion").any { bajo.contains(it) } -> false
            else -> null
        }
        return Salud(
            internetOk = internet,
            rxDbm = numeroCerca(texto, listOf("RX", "Recepción", "Recepcion", "Received Optical", "Potencia recibida", "Rx Power")),
            txDbm = numeroCerca(texto, listOf("TX", "Transmisión", "Transmision", "Transmitted Optical", "Tx Power")),
            uptime = valorTras(texto, listOf("Tiempo de actividad", "Uptime", "Tiempo encendido", "System Up Time")),
            sesionPppoe = valorTras(texto, listOf("Duración de la sesión", "Duracion de la sesion", "PPPoE", "Tiempo de conexión", "Tiempo de conexion")),
            errores = valorTras(texto, listOf("Errores", "Errors", "CRC")),
            modelo = Regex("G-1425G-[A-Z]").find(texto)?.value
        )
    }

    fun dispositivos(htmls: List<String>): List<Dispositivo> {
        val resultado = linkedMapOf<String, Dispositivo>()
        val ipRe = Regex("\\b(192\\.168\\.\\d{1,3}\\.\\d{1,3})\\b")
        val macRe = Regex("(?i)\\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\\b")
        for (html in htmls) {
            for (linea in textoPlano(html).lines()) {
                val ip = ipRe.find(linea)?.value ?: continue
                if (ip.endsWith(".254") || ip.endsWith(".1")) continue
                val celdas = linea.split("|").map { it.trim() }.filter { it.isNotEmpty() }
                if (celdas.size < 2) continue
                val nombre = celdas.firstOrNull {
                    !ipRe.containsMatchIn(it) && !macRe.containsMatchIn(it) &&
                        it.length in 2..40 && !it.lowercase().contains("dispositivo") &&
                        !it.lowercase().contains("nombre") && !it.lowercase().contains("host")
                } ?: continue
                val bajo = linea.lowercase()
                val banda = when {
                    bajo.contains("5g") || bajo.contains("5 ghz") || bajo.contains("ssid5") -> "5 GHz"
                    bajo.contains("2.4") || bajo.contains("ssid1") -> "2.4 GHz"
                    bajo.contains("ethernet") || bajo.contains("cable") || bajo.contains("lan") -> "Cable"
                    else -> "WiFi"
                }
                val activo = !listOf("inactivo", "inactive", "desconectado", "offline").any { bajo.contains(it) }
                val clave = nombre.lowercase() + ip
                resultado[clave] = Dispositivo(nombre, inferirTipo(nombre), banda, ip, activo)
            }
        }
        return resultado.values.sortedWith(compareByDescending<Dispositivo> { it.activo }.thenBy { it.nombre.lowercase() })
    }

    /** Extrae el formulario de login: acción y nombres de campos usuario/contraseña y ocultos. */
    data class Formulario(val accion: String, val campoUsuario: String, val campoContrasena: String, val ocultos: Map<String, String>)

    fun formularioLogin(html: String): Formulario? {
        val formRe = Regex("(?is)<form[^>]*>(.*?)</form>")
        for (f in formRe.findAll(html)) {
            val bloque = f.value
            if (!bloque.lowercase().contains("password")) continue
            val accion = Regex("(?i)action\\s*=\\s*[\"']([^\"']*)[\"']").find(bloque)?.groupValues?.get(1) ?: ""
            var usuario: String? = null
            var contrasena: String? = null
            val ocultos = mutableMapOf<String, String>()
            for (input in Regex("(?is)<input[^>]*>").findAll(bloque)) {
                val tag = input.value
                val nombre = Regex("(?i)name\\s*=\\s*[\"']([^\"']+)[\"']").find(tag)?.groupValues?.get(1) ?: continue
                val tipo = Regex("(?i)type\\s*=\\s*[\"']([^\"']+)[\"']").find(tag)?.groupValues?.get(1)?.lowercase() ?: "text"
                val valor = Regex("(?i)value\\s*=\\s*[\"']([^\"']*)[\"']").find(tag)?.groupValues?.get(1) ?: ""
                when {
                    tipo == "password" -> contrasena = nombre
                    tipo == "hidden" -> ocultos[nombre] = valor
                    tipo == "text" || tipo == "email" -> if (usuario == null) usuario = nombre
                }
            }
            if (contrasena != null) return Formulario(accion, usuario ?: "username", contrasena, ocultos)
        }
        return null
    }

    fun pareceLogin(html: String): Boolean {
        val bajo = html.lowercase()
        return bajo.contains("password") && (bajo.contains("login") || bajo.contains("iniciar") || bajo.contains("contraseña") || bajo.contains("contrasena"))
    }
}
