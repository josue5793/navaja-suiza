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
            var desde = 0
            while (true) {
                val i = texto.lowercase().indexOf(et.lowercase(), desde)
                if (i < 0) break
                val ventana = texto.substring(i, minOf(texto.length, i + 160))
                val m = Regex("(-?\\d+[.,]\\d+|-?\\d+)\\s*dBm", RegexOption.IGNORE_CASE).find(ventana)
                    ?: Regex("(-\\d+[.,]\\d+)").find(ventana)
                if (m != null) return m.groupValues[1].replace(',', '.').toDoubleOrNull()
                desde = i + et.length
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
            listOf("desconectado", "disconnected", "sin conexión", "sin conexion").any { bajo.contains(it) } -> false
            listOf("conectado", "connected", "ningún error", "ningun error").any { bajo.contains(it) } -> true
            else -> null
        }
        return Salud(
            internetOk = internet,
            rxDbm = numeroCerca(texto, listOf("Potencia óptica recibida", "Potencia optica recibida", "Potencia recibida", "Received Optical Power", "Rx Power", "RX", "Recepción", "Recepcion", "Nivel óptico recibido", "Nivel optico recibido")),
            txDbm = numeroCerca(texto, listOf("Potencia óptica transmitida", "Potencia optica transmitida", "Potencia enviada", "Transmitted Optical Power", "Tx Power", "TX", "Transmisión", "Transmision")),
            uptime = valorTras(texto, listOf("Tiempo de actividad", "Tiempo de funcionamiento", "System Up Time", "System Uptime", "Uptime", "Tiempo encendido")),
            sesionPppoe = valorTras(texto, listOf("Duración de la sesión", "Duracion de la sesion", "Tiempo de conexión PPPoE", "Tiempo de conexion PPPoE", "Sesión PPPoE", "Sesion PPPoE", "PPPoE")),
            errores = valorTras(texto, listOf("Errores", "Errors", "CRC")),
            modelo = Regex("G-1425G-[A-Z]").find(texto)?.value
        )
    }

    fun dispositivos(htmls: List<String>): List<Dispositivo> {
        val resultado = linkedMapOf<String, Dispositivo>()
        val ipRe = Regex("\\b(192\\.168\\.\\d{1,3}\\.\\d{1,3})\\b")
        val macRe = Regex("(?i)\\b([0-9a-f]{2}[:-]){5}[0-9a-f]{2}\\b")
        val interfazRe = Regex("(?i)\\b(wlan\\d|eth\\d*|ssid\\d)\\b")
        val estados = listOf("activo", "inactivo", "active", "inactive", "conectado",
            "desconectado", "connected", "disconnected", "online", "offline")
        for (html in htmls) {
            for (linea in textoPlano(html).lines()) {
                val ip = ipRe.find(linea)?.value
                val mac = macRe.find(linea)?.value
                val interfaz = interfazRe.find(linea)?.value?.lowercase()
                if (ip == null && mac == null && interfaz == null) continue
                if (ip != null && (ip.endsWith(".254") || ip.endsWith(".1"))) continue
                val celdas = linea.split("|").map { it.trim() }.filter { it.isNotEmpty() }
                if (celdas.size < 2) continue
                val nombre = celdas.firstOrNull { c ->
                    val cl = c.lowercase()
                    !ipRe.containsMatchIn(c) && !macRe.containsMatchIn(c) &&
                        !interfazRe.matches(c) && cl !in estados &&
                        c.length in 2..40 &&
                        !cl.contains("dispositivo") && !cl.contains("nombre") &&
                        !cl.contains("host") && !cl.contains("interfaz") &&
                        !cl.contains("interface") && !cl.contains("estado") &&
                        !cl.contains("status") && !cl.contains("dirección") &&
                        !cl.contains("direccion") && !cl.contains("mac")
                } ?: continue
                val bajo = linea.lowercase()
                val banda = when {
                    interfaz == "wlan1" || bajo.contains("5 ghz") || bajo.contains("5ghz") ||
                        bajo.contains("ssid5") || bajo.contains("5g") -> "5 GHz"
                    interfaz == "wlan0" || bajo.contains("2.4") || bajo.contains("ssid1") -> "2.4 GHz"
                    (interfaz != null && interfaz.startsWith("eth")) ||
                        bajo.contains("ethernet") || bajo.contains("cable") -> "Cable"
                    else -> "WiFi"
                }
                val activo = !listOf("inactivo", "inactive", "desconectado", "disconnected", "offline")
                    .any { bajo.contains(it) }
                val clave = (mac?.lowercase() ?: nombre.lowercase()) + (ip ?: "")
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
            if (contrasena != null) return Formulario(accion, usuario ?: "name", contrasena, ocultos)
        }
        return null
    }

    fun pareceLogin(html: String): Boolean {
        val bajo = html.lowercase()
        val tieneClave = bajo.contains("type=\"password\"") || bajo.contains("type='password'") ||
            bajo.contains("name=\"pswd\"") || bajo.contains("name='pswd'")
        return tieneClave && (bajo.contains("terminal óptica") || bajo.contains("terminal optica") ||
            bajo.contains("login") || bajo.contains("acceso") || bajo.contains("iniciar") ||
            bajo.contains("contraseña") || bajo.contains("contrasena") || bajo.contains("clave de acceso"))
    }

    fun pareceAutenticado(html: String): Boolean {
        if (pareceLogin(html)) return false
        val bajo = html.lowercase()
        return listOf("device_status.cgi", "overview.cgi", "lan_status.cgi", "wan_status.cgi",
            "cerrar sesión", "cerrar sesion", "logout", "salir").any { bajo.contains(it) }
    }

    // ---- Análisis del JavaScript de login (form action="javascript:submit();") ----

    fun scriptsEn(html: String): List<String> =
        Regex("(?i)<script[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']")
            .findAll(html).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }
            .distinct().toList()

    fun scriptsEnLinea(html: String): List<String> =
        Regex("(?is)<script(?![^>]+src\\s*=)[^>]*>(.*?)</script>")
            .findAll(html).map { it.groupValues[1] }.filter { it.isNotBlank() }.toList()

    data class PlanLogin(val destino: String?, val transformacion: String, val fragmento: String,
                         val submitCompleto: String = "")

    private fun cuerpoFuncion(js: String, nombre: String): String? {
        val patrones = listOf(
            Regex("(?i)function\\s+$nombre\\s*\\([^)]*\\)\\s*\\{"),
            Regex("(?i)\\b$nombre\\s*=\\s*function\\s*\\([^)]*\\)\\s*\\{")
        )
        for (p in patrones) {
            val m = p.find(js) ?: continue
            var nivel = 1
            var i = m.range.last + 1
            while (i < js.length && nivel > 0) {
                when (js[i]) { '{' -> nivel++; '}' -> nivel-- }
                i++
            }
            return js.substring(m.range.first, minOf(i, js.length))
        }
        return null
    }

    /**
     * Redacta valores de contraseña, token CSRF y nonce conservando nombres
     * de variables y estructura. La clave pública (pubkey) no es secreta y
     * se conserva. El lookbehind evita tocar concatenaciones tipo
     * '&password=' + password, que no contienen el valor real.
     */
    fun sanitizarCompleto(js: String, maximo: Int = 24000): String {
        var s = js.replace(
            Regex("(?i)(?<![\\w'\"&])(csrf_token|token|nonce|pswd|password|passwd|clave|enckey|enciv)(\\.value)?(\\s*[:=]\\s*)(\"[\\s\\S]*?\"|\'[\\s\\S]*?\')"),
            "$1$2$3\"***\"")
        s = s.trim()
        return if (s.length > maximo) s.substring(0, maximo) + "\n…(truncado)" else s
    }

    fun sanitizarJs(js: String): String {
        var s = sanitizarCompleto(js, Int.MAX_VALUE)
        s = s.replace(Regex("\\s+"), " ").trim()
        return if (s.length > 700) s.substring(0, 700) + "…" else s
    }

    /**
     * Extrae la definición de pubkey tal como aparece en la página o sus
     * scripts (clave pública RSA, no secreta), incluida concatenación de
     * cadenas o bloque PEM si viene así.
     */
    fun extraerPubkey(textos: List<String>): String? {
        val todo = textos.joinToString("\n")
        Regex("(?is)-----BEGIN PUBLIC KEY-----.*?-----END PUBLIC KEY-----")
            .find(todo)?.let { return it.value.trim() }
        val asignacion = Regex(
            "(?is)\\b(?:var\\s+|let\\s+|const\\s+)?pubkey\\s*=\\s*" +
            "((?:\"[\\s\\S]*?\"|\'[\\s\\S]*?\')(?:\\s*\\+\\s*(?:\"[\\s\\S]*?\"|\'[\\s\\S]*?\'))*|\\[[\\s\\S]*?\\]|\\{[\\s\\S]*?\\})\\s*;?")
        return asignacion.find(todo)?.value?.trim()?.let { sanitizarCompleto(it) }
    }

    /**
     * Busca submit() en los scripts del login y extrae el destino real del
     * POST y si la clave se transforma (md5/sha1/sha256/base64) antes.
     */
    fun analizarSubmit(scripts: List<String>): PlanLogin {
        val todo = scripts.joinToString("\n")
        val cuerpo = cuerpoFuncion(todo, "submit")
        val zona = cuerpo ?: todo
        val destino = listOf(
            Regex("(?i)\\.action\\s*=\\s*[\"']([^\"']+)[\"']"),
            Regex("(?i)action\\s*=\\s*[\"']([^\"']+\\.cgi[^\"']*)[\"']"),
            Regex("(?i)(?:fetch|ajax|open)\\s*\\(\\s*[\"'](?:POST|GET)[\"']\\s*,\\s*[\"']([^\"']+)[\"']"),
            Regex("(?i)(?:fetch|url)\\s*[:=(]\\s*[\"']([^\"']+\\.cgi[^\"']*)[\"']"),
            Regex("(?i)location(?:\\.href)?\\s*=\\s*[\"']([^\"']+\\.cgi[^\"']*)[\"']")
        ).firstNotNullOfOrNull { re ->
            re.find(zona)?.groupValues?.get(1)?.takeIf {
                !it.startsWith("javascript:", ignoreCase = true) && it.isNotBlank()
            }
        } ?: Regex("(?i)[\"'](/?[\\w./-]*login[\\w./-]*\\.cgi[^\"']*)[\"']")
            .find(zona)?.groupValues?.get(1)

        val bajo = zona.lowercase()
        val transformacion = when {
            listOf("encrypt_post_data", "jsencrypt", "sjcl.encrypt", "crypto_page")
                .any { bajo.contains(it) } -> "cifrado"
            listOf("md5(", "hex_md5", "calc_md5", "md5hash").any { bajo.contains(it) } -> "md5"
            listOf("sha1(", "hex_sha1", "calc_sha1").any { bajo.contains(it) } -> "sha1"
            listOf("sha256(", "hex_sha256", "calc_sha256").any { bajo.contains(it) } -> "sha256"
            bajo.contains("btoa(") -> "base64"
            else -> "plano"
        }
        val fragmento = when {
            cuerpo != null -> sanitizarJs(cuerpo)
            todo.isNotBlank() -> "(no se encontró submit(); scripts revisados: ${scripts.size})"
            else -> "(sin scripts en la página de login)"
        }
        val completo = if (cuerpo != null) sanitizarCompleto(cuerpo) else ""
        return PlanLogin(destino, transformacion, fragmento, completo)
    }
}
