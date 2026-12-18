package com.josue.navajasuiza

import java.net.ConnectException
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Base64

/**
 * Adaptador de SOLO LECTURA para Nokia G-1425G-A (Infinitum/Telmex).
 *
 * El login del panel es <form action="javascript:submit();"> con campos
 * name/pswd: el destino real y la posible transformación de la clave los
 * fija la función submit() en los scripts de la página. Este adaptador
 * descarga esos scripts, los analiza y prueba estrategias en orden.
 * Ya autenticado lee las rutas CGI reales del firmware. No envía ninguna
 * petición que modifique configuración. La contraseña nunca se registra
 * en el diagnóstico.
 */
class NokiaG1425GAdapter : ModemAdapter {

    private val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)
    private val diagnostico = mutableListOf<String>()

    private fun pedir(url: String, post: Map<String, String>? = null,
                      registrar: Boolean = true): Pair<Int, String> {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 8000
        con.readTimeout = 20000
        con.instanceFollowRedirects = true
        con.setRequestProperty("User-Agent", "NavajaSuiza/0.1.2 (solo lectura)")
        con.setRequestProperty("Referer", url.substringBeforeLast("/") + "/")
        val cookieHeader = cookies.cookieStore.cookies.joinToString("; ") { "${it.name}=${it.value}" }
        if (cookieHeader.isNotEmpty()) con.setRequestProperty("Cookie", cookieHeader)
        if (post != null) {
            con.requestMethod = "POST"
            con.doOutput = true
            con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            val cuerpo = post.entries.joinToString("&") {
                URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
            }
            con.outputStream.use { it.write(cuerpo.toByteArray(Charsets.UTF_8)) }
        }
        val codigo = con.responseCode
        con.headerFields["Set-Cookie"]?.forEach { sc ->
            runCatching { cookies.cookieStore.add(URL(url).toURI(), java.net.HttpCookie.parse(sc).first()) }
        }
        val flujo = if (codigo in 200..399) con.inputStream else con.errorStream
        val bytes = flujo?.readBytes() ?: ByteArray(0)
        var texto = String(bytes, Charsets.UTF_8)
        if (texto.contains('�')) texto = String(bytes, Charsets.ISO_8859_1)
        if (registrar) diagnostico.add(
            "${if (post == null) "GET" else "POST"} $url → $codigo (${bytes.size} bytes)")
        return codigo to texto
    }

    private fun transformar(clave: String, como: String): String = when (como) {
        "md5", "sha1", "sha256" -> {
            val algo = when (como) { "md5" -> "MD5"; "sha1" -> "SHA-1"; else -> "SHA-256" }
            MessageDigest.getInstance(algo).digest(clave.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }
        "base64" -> Base64.getEncoder().encodeToString(clave.toByteArray(Charsets.UTF_8))
        else -> clave
    }

    private fun absoluta(base: String, ruta: String): String = when {
        ruta.startsWith("http://") || ruta.startsWith("https://") -> ruta
        ruta.startsWith("/") -> base + ruta
        else -> "$base/$ruta"
    }

    /** Intenta autenticar. Devuelve true si la sesión quedó activa. */
    private fun autenticar(base: String, usuario: String, contrasena: String,
                           paginaLogin: String): Boolean {
        val form = Parser.formularioLogin(paginaLogin)
        val campoUsuario = form?.campoUsuario ?: "name"
        val campoClave = form?.campoContrasena ?: "pswd"
        val ocultos = form?.ocultos ?: emptyMap()
        diagnostico.add("Formulario: campos $campoUsuario/$campoClave, " +
            "ocultos=${ocultos.keys}, action=${form?.accion ?: "(sin form)"}")

        // Descargar scripts de la página de login y analizar submit()
        val rutasScripts = Parser.scriptsEn(paginaLogin)
        diagnostico.add("Scripts del login: " +
            if (rutasScripts.isEmpty()) "(ninguno externo)" else rutasScripts.joinToString(", "))
        val textos = Parser.scriptsEnLinea(paginaLogin).toMutableList()
        val scriptsDescargados = linkedMapOf<String, String>()
        for (ruta in rutasScripts.take(8)) {
            runCatching {
                val (codigo, js) = pedir(absoluta(base, ruta))
                if (codigo in 200..299 && js.isNotBlank()) {
                    textos.add(js)
                    scriptsDescargados[ruta] = js
                }
            }
        }
        val plan = Parser.analizarSubmit(textos)
        diagnostico.add("submit(): destino=${plan.destino ?: "(no descubierto)"}, " +
            "transformación=${plan.transformacion}")
        diagnostico.add("Fragmento submit(): ${plan.fragmento}")

        // Estrategias en orden, sin repetir y con tope para no bloquear la cuenta
        val estrategias = linkedSetOf<Pair<String, String>>()
        if (plan.destino != null) estrategias.add(plan.destino to plan.transformacion)
        if (form != null && form.accion.isNotBlank() &&
            !form.accion.startsWith("javascript:", ignoreCase = true))
            estrategias.add(form.accion to plan.transformacion)
        estrategias.add("/" to "plano")
        if (plan.transformacion != "md5") estrategias.add((plan.destino ?: "/") to "md5")
        estrategias.add("/login.cgi" to "plano")

        if (plan.transformacion == "cifrado") {
            diagnostico.add("Login cifrado detectado (crypto_page/JSEncrypt/SJCL): " +
                "no se intentan claves en plano ni MD5; esta versión captura el " +
                "algoritmo exacto en el diagnóstico ampliado.")
        }
        for ((destino, como) in if (plan.transformacion == "cifrado") emptyList() else estrategias.take(4)) {
            val datos = ocultos.toMutableMap()
            datos[campoUsuario] = usuario
            datos[campoClave] = transformar(contrasena, como)
            diagnostico.add("Intento de login: POST $destino (clave $como)")
            val (codigo, respuesta) = runCatching { pedir(absoluta(base, destino), datos) }
                .getOrElse { -1 to "" }
            if (codigo in 200..399 && Parser.pareceAutenticado(respuesta)) return true
            if (codigo in 200..399 && !Parser.pareceLogin(respuesta)) {
                // Respuesta ambigua: comprobar con una ruta CGI conocida
                val (c2, sonda) = runCatching { pedir("$base/device_status.cgi") }
                    .getOrElse { -1 to "" }
                if (c2 in 200..299 && !Parser.pareceLogin(sonda)) return true
            }
        }
        val nombresCookies = cookies.cookieStore.cookies.map { it.name }.distinct()
        diagnostico.add("Cookies tras intentos: " +
            if (nombresCookies.isEmpty()) "(ninguna)" else nombresCookies.joinToString(", "))

        // Diagnóstico ampliado solo cuando el login falla: código del panel
        // para descifrar el protocolo exacto. Sin contraseñas ni tokens:
        // sanitizarCompleto redacta password/token/nonce; pubkey es pública.
        diagnostico.add("--- Diagnóstico ampliado: código del panel, sin contraseñas ni tokens ---")
        val cryptoPage = scriptsDescargados.entries
            .firstOrNull { it.key.lowercase().contains("crypto_page") }
        if (cryptoPage != null) {
            diagnostico.add("crypto_page.js completo (${cryptoPage.key}):\n" +
                Parser.sanitizarCompleto(cryptoPage.value))
        } else {
            diagnostico.add("crypto_page.js: (no se descargó; scripts vistos: " +
                scriptsDescargados.keys.joinToString(", ") + ")")
        }
        val pubkey = Parser.extraerPubkey(listOf(paginaLogin) + textos)
        diagnostico.add("pubkey (clave pública): " +
            (pubkey ?: "(no encontrada en la página ni en sus scripts)"))
        if (plan.submitCompleto.isNotBlank()) {
            diagnostico.add("submit() completo (sanitizado):\n" + plan.submitCompleto)
        }
        diagnostico.add("--- Fin del diagnóstico ampliado ---")
        return false
    }

    override fun leer(host: String, usuario: String, contrasena: String): Resultado {
        val base = "http://$host"
        try {
            val (_, inicio) = pedir("$base/")
            var autenticado = Parser.pareceAutenticado(inicio)
            if (!autenticado) {
                autenticado = autenticar(base, usuario, contrasena, inicio)
                if (!autenticado) {
                    return Resultado.Error(
                        "El módem rechazó el acceso. Revisa usuario y contraseña del panel " +
                            "(no es la clave WiFi). Si son correctos, usa «Copiar diagnóstico» " +
                            "y mándaselo a Titi.",
                        diagnostico.toList())
                }
            }

            // Rutas CGI reales del firmware (verificadas en el panel de Josué)
            val rutasSalud = listOf(
                "/device_status.cgi", "/overview.cgi", "/wan_status.cgi?gpon",
                "/show_wan_status.cgi?ipv4", "/show_lan_status.cgi", "/statistics.cgi")
            val rutaDispositivos = "/lan_status.cgi?wlan"

            fun descargar(rutas: List<String>): MutableMap<String, String> {
                val paginas = mutableMapOf<String, String>()
                for (ruta in rutas) {
                    runCatching {
                        val (codigo, html) = pedir(base + ruta)
                        if (codigo in 200..299 && html.length > 100) paginas[ruta] = html
                    }
                }
                return paginas
            }

            var paginas = descargar(rutasSalud + rutaDispositivos)
            // Sesión expirada a mitad de camino: reautenticar una vez
            if (paginas.values.any { Parser.pareceLogin(it) } ||
                paginas.values.none { !Parser.pareceLogin(it) }) {
                diagnostico.add("Sesión expirada o sin datos: reautenticando…")
                val (_, login2) = pedir("$base/")
                if (autenticar(base, usuario, contrasena, login2)) {
                    paginas = descargar(rutasSalud + rutaDispositivos)
                }
            }

            val htmlsSalud = rutasSalud.mapNotNull { paginas[it] }
                .filter { !Parser.pareceLogin(it) }
            val htmlDispositivos = listOfNotNull(paginas[rutaDispositivos], paginas["/show_lan_status.cgi"])
                .filter { !Parser.pareceLogin(it) }
            val salud = Parser.salud(htmlsSalud)
            val dispositivos = Parser.dispositivos(htmlDispositivos)
            if (salud.rxDbm == null && dispositivos.isEmpty() && salud.uptime == null) {
                return Resultado.Error(
                    "Entré al módem pero no reconocí los datos en sus páginas CGI. " +
                        "Usa «Copiar diagnóstico» y mándaselo a Titi para ajustar el adaptador.",
                    diagnostico.toList())
            }
            return Resultado.Ok(Lectura(salud, dispositivos, diagnostico.toList()))
        } catch (e: UnknownHostException) {
            return Resultado.Error("No estás en la red de Casa: no se encontró el módem en $host.", diagnostico.toList())
        } catch (e: ConnectException) {
            return Resultado.Error("No estás en la red de Casa o el módem no responde en $host.", diagnostico.toList())
        } catch (e: SocketTimeoutException) {
            return Resultado.Error("El módem tardó demasiado en responder. Inténtalo de nuevo cerca de él.", diagnostico.toList())
        } catch (e: Exception) {
            return Resultado.Error("Error de conexión: ${e.message}", diagnostico.toList())
        }
    }
}

object Demo {
    fun lectura(): Lectura = Lectura(
        Salud(true, -16.6, 2.3, "7 días, 6 h", "5 h 28 min", "0", "G-1425G-A"),
        listOf(
            Dispositivo("Telefono-Ejemplo", "Teléfono", "5 GHz", "192.168.1.120", true),
            Dispositivo("TV-Ejemplo", "Televisión", "5 GHz", "192.168.1.121", true),
            Dispositivo("Camara-Ejemplo", "Cámara IP", "2.4 GHz", "192.168.1.122", true),
            Dispositivo("Deco-Ejemplo", "Equipo de red", "Cable", "192.168.1.252", true),
            Dispositivo("Tablet-Ejemplo", "Dispositivo", "2.4 GHz", "192.168.1.123", false)
        ),
        listOf("MODO DEMOSTRACIÓN: datos de ejemplo inventados, no es tu módem.")
    )
}
