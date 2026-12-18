package com.josue.navajasuiza

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.net.ConnectException
import java.net.SocketTimeoutException

/**
 * Adaptador de SOLO LECTURA para Nokia G-1425G-A (Infinitum/Telmex).
 * Entra al panel web interno con cookies y lee páginas de estado.
 * No envía ninguna petición que modifique configuración.
 */
class NokiaG1425GAdapter : ModemAdapter {

    private val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)
    private val diagnostico = mutableListOf<String>()

    private fun pedir(url: String, post: Map<String, String>? = null): Pair<Int, String> {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 8000
        con.readTimeout = 20000
        con.instanceFollowRedirects = true
        con.setRequestProperty("User-Agent", "NavajaSuiza/0.1 (solo lectura)")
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
        val texto = flujo?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
        diagnostico.add("${if (post == null) "GET" else "POST"} $url → $codigo (${texto.length} bytes)")
        return codigo to texto
    }

    override fun leer(host: String, usuario: String, contrasena: String): Resultado {
        val base = "http://$host"
        try {
            val (_, inicio) = pedir("$base/")
            val form = Parser.formularioLogin(inicio)
            if (form != null) {
                val accion = when {
                    form.accion.isEmpty() -> "$base/"
                    form.accion.startsWith("http") -> form.accion
                    form.accion.startsWith("/") -> base + form.accion
                    else -> "$base/${form.accion}"
                }
                val datos = form.ocultos.toMutableMap()
                datos[form.campoUsuario] = usuario
                datos[form.campoContrasena] = contrasena
                val (_, respuesta) = pedir(accion, datos)
                if (Parser.pareceLogin(respuesta) && Parser.formularioLogin(respuesta) != null) {
                    // Puede ser que el panel pida además campos con otros nombres: segundo intento común.
                    val datos2 = mapOf("username" to usuario, "password" to contrasena)
                    val (_, respuesta2) = pedir(accion, datos2)
                    if (Parser.pareceLogin(respuesta2)) {
                        return Resultado.Error(
                            "El módem rechazó el acceso. Revisa usuario y contraseña del panel (no es la clave WiFi).",
                            diagnostico.toList()
                        )
                    }
                }
            }
            val rutas = listOf(
                "/", "/status.html", "/estado.html", "/deviceinfo.html", "/info.html",
                "/lan_status.html", "/connected_devices.html", "/devices.html",
                "/home_network.html", "/wlan_status.html", "/optical.html", "/gpon.html"
            )
            val paginas = mutableListOf(inicio)
            for (ruta in rutas.drop(1)) {
                runCatching {
                    val (codigo, html) = pedir(base + ruta)
                    if (codigo in 200..299 && html.length > 200 && !Parser.pareceLogin(html)) paginas.add(html)
                }
            }
            val salud = Parser.salud(paginas)
            val dispositivos = Parser.dispositivos(paginas)
            if (salud.rxDbm == null && dispositivos.isEmpty()) {
                return Resultado.Error(
                    "Entré al módem pero no reconocí los datos en sus páginas. " +
                        "Usa «Copiar diagnóstico» y mándaselo a Titi para ajustar el adaptador.",
                    diagnostico.toList()
                )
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
