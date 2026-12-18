package com.josue.navajasuiza

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var store: SecureStore
    private lateinit var raiz: LinearLayout
    private var diagnosticoActual: List<String> = emptyList()
    private var contenedorActualizacion: LinearLayout? = null
    private var releasePendiente: Actualizacion.Release? = null

    private val fondo = Color.parseColor("#0F172A")
    private val tarjeta = Color.parseColor("#1E293B")
    private val texto = Color.WHITE
    private val suave = Color.parseColor("#94A3B8")
    private val acento = Color.parseColor("#38BDF8")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SecureStore(this)
        val scroll = ScrollView(this)
        raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 48)
            setBackgroundColor(fondo)
        }
        scroll.addView(raiz)
        setContentView(scroll)
        if (store.tienePin()) pantallaPin() else pantallaPrincipal()
    }

    private fun titulo(t: String, tam: Float = 26f): TextView = TextView(this).apply {
        text = t; textSize = tam; setTextColor(texto); typeface = Typeface.DEFAULT_BOLD
        setPadding(0, 8, 0, 8)
    }

    private fun texto(t: String, color: Int = texto, tam: Float = 16f): TextView = TextView(this).apply {
        text = t; textSize = tam; setTextColor(color); setPadding(0, 4, 0, 4)
    }

    private fun boton(t: String, accion: () -> Unit): Button = Button(this).apply {
        text = t; textSize = 16f
        setBackgroundColor(acento); setTextColor(Color.parseColor("#082F49"))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 12, 0, 12) }
        setOnClickListener { accion() }
    }

    private fun campo(hint: String, valor: String = "", clave: Boolean = false): EditText = EditText(this).apply {
        this.hint = hint; setText(valor); setTextColor(texto); setHintTextColor(suave)
        setBackgroundColor(tarjeta); setPadding(28, 24, 28, 24)
        if (clave) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 8, 0, 8) }
    }

    private fun tarjeta(vistas: List<View>): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(tarjeta); setPadding(32, 24, 32, 24)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 12, 0, 12) }
        vistas.forEach { addView(it) }
    }

    private fun pantallaPin() {
        raiz.removeAllViews()
        raiz.addView(titulo("🔧 Navaja Suiza"))
        raiz.addView(texto("Escribe tu PIN para entrar.", suave))
        val pin = campo("PIN", clave = true).apply { inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD }
        raiz.addView(pin)
        val error = texto("", Color.parseColor("#F87171"))
        raiz.addView(error)
        raiz.addView(boton("Entrar") {
            if (store.pinCorrecto(pin.text.toString())) pantallaPrincipal()
            else error.text = "PIN incorrecto."
        })
    }

    private fun pantallaPrincipal() {
        raiz.removeAllViews()
        raiz.addView(titulo("🔧 Navaja Suiza"))
        raiz.addView(texto("Perfil Casa · Nokia G-1425G-A · solo lectura · v${Actualizacion.VERSION_ACTUAL}", suave, 14f))

        val act = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        contenedorActualizacion = act
        raiz.addView(act)
        raiz.addView(boton("Buscar actualización") { buscarActualizacion(manual = true) })
        buscarActualizacion(manual = false)

        val host = campo("Dirección del módem", store.leer("host") ?: "192.168.1.254")
        val usuario = campo("Usuario del panel", store.leer("usuario") ?: "")
        val contrasena = campo("Contraseña del panel", store.leer("contrasena") ?: "", clave = true)
        raiz.addView(tarjeta(listOf(texto("Acceso al módem", acento), host, usuario, contrasena,
            texto("Se guarda cifrado en este teléfono. No es la clave WiFi.", suave, 13f))))

        val estado = texto("", suave)
        raiz.addView(estado)
        val resultados = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        raiz.addView(boton("Conectar y revisar") {
            store.guardar("host", host.text.toString().trim())
            store.guardar("usuario", usuario.text.toString().trim())
            store.guardar("contrasena", contrasena.text.toString())
            estado.text = "Conectando con el módem… puede tardar unos segundos."
            resultados.removeAllViews()
            thread {
                val r = NokiaG1425GAdapter().leer(
                    host.text.toString().trim(), usuario.text.toString().trim(), contrasena.text.toString()
                )
                runOnUiThread {
                    when (r) {
                        is Resultado.Ok -> { estado.text = ""; mostrar(resultados, r.lectura, demo = false) }
                        is Resultado.Error -> {
                            diagnosticoActual = r.diagnostico
                            estado.text = "⚠️ " + r.mensaje
                            resultados.addView(boton("Copiar diagnóstico para Titi") { copiarDiagnostico() })
                            resultados.addView(texto(
                                "El diagnóstico incluye código del panel (crypto_page.js, " +
                                "clave pública y submit()) sin contraseñas ni tokens.",
                                suave, 13f))
                            resultados.addView(boton("Ver modo demostración") {
                                estado.text = ""; mostrar(resultados, Demo.lectura(), demo = true)
                            })
                        }
                    }
                }
            }
        })
        raiz.addView(boton("Ver modo demostración") {
            estado.text = ""; mostrar(resultados, Demo.lectura(), demo = true)
        })
        raiz.addView(resultados)

        val pinNuevo = campo("PIN nuevo de 4 dígitos (opcional)", clave = true).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        raiz.addView(tarjeta(listOf(texto("Bloqueo de la app", acento), pinNuevo,
            boton("Guardar PIN") {
                val p = pinNuevo.text.toString()
                if (p.length >= 4) { store.guardarPin(p); Toast.makeText(this, "PIN guardado", Toast.LENGTH_SHORT).show() }
                else Toast.makeText(this, "El PIN debe tener al menos 4 dígitos", Toast.LENGTH_SHORT).show()
            })))

        val hist = store.historial()
        if (hist.isNotEmpty()) {
            raiz.addView(tarjeta(listOf(texto("Historial local", acento)) + hist.take(10).map { texto(it, suave, 14f) }))
        }
        raiz.addView(texto("Fase 1 · solo lectura: esta app no cambia nada en tu módem.", suave, 13f).apply {
            gravity = Gravity.CENTER
        })
    }

    // ---- Actualizador (issue #7): consulta Releases del repo público ----

    private fun buscarActualizacion(manual: Boolean) {
        val cont = contenedorActualizacion ?: return
        if (manual) {
            cont.removeAllViews()
            cont.addView(texto("Buscando actualización…", suave, 14f))
        }
        thread {
            val resultado = runCatching {
                val con = URL(Actualizacion.URL_ULTIMO_RELEASE).openConnection() as HttpURLConnection
                con.connectTimeout = 8000; con.readTimeout = 15000
                con.setRequestProperty("Accept", "application/vnd.github+json")
                con.setRequestProperty("User-Agent", "NavajaSuiza/${Actualizacion.VERSION_ACTUAL}")
                val codigo = con.responseCode
                val cuerpo = (if (codigo in 200..299) con.inputStream else con.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
                codigo to cuerpo
            }
            runOnUiThread {
                val cont2 = contenedorActualizacion ?: return@runOnUiThread
                cont2.removeAllViews()
                val (codigo, cuerpo) = resultado.getOrElse { -1 to "" }
                val release = if (codigo in 200..299) Actualizacion.parsearRelease(cuerpo) else null
                when {
                    release == null -> if (manual) cont2.addView(texto(
                        "No se pudo revisar si hay actualización (sin Internet o GitHub no respondió).",
                        suave, 14f))
                    Actualizacion.esNueva(release.tag) && release.urlApk != null -> {
                        releasePendiente = release
                        val notas = release.notas.trim().take(600)
                        cont2.addView(tarjeta(listOf(
                            texto("⬆️ Actualización disponible: ${release.tag}", Color.parseColor("#FBBF24")),
                            texto("Tienes la v${Actualizacion.VERSION_ACTUAL}.", suave, 14f),
                            texto(notas.ifEmpty { "Sin notas de la versión." }, suave, 14f),
                            boton("Actualizar ahora") { descargarEInstalar(release) }
                        )))
                    }
                    manual -> cont2.addView(texto(
                        "✅ Ya tienes la última versión (v${Actualizacion.VERSION_ACTUAL}).", suave, 14f))
                }
            }
        }
    }

    private fun descargarEInstalar(release: Actualizacion.Release) {
        val cont = contenedorActualizacion ?: return
        val urlApk = release.urlApk ?: return
        if (!packageManager.canRequestPackageInstalls()) {
            cont.removeAllViews()
            cont.addView(tarjeta(listOf(
                texto("Permiso para instalar", acento),
                texto("Android necesita que permitas a Navaja Suiza instalar aplicaciones. " +
                    "Actívalo en la siguiente pantalla y vuelve a tocar «Actualizar ahora».", suave, 14f),
                boton("Abrir permiso de instalación") {
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")))
                },
                boton("Actualizar ahora") { descargarEInstalar(release) }
            )))
            return
        }
        cont.removeAllViews()
        val progreso = texto("Descargando actualización ${release.tag}…", suave, 14f)
        cont.addView(progreso)
        thread {
            val destino = File(filesDir, ApkProvider.NOMBRE_ARCHIVO)
            val ok = runCatching {
                val con = URL(urlApk).openConnection() as HttpURLConnection
                con.connectTimeout = 10000; con.readTimeout = 60000
                con.instanceFollowRedirects = true
                con.setRequestProperty("User-Agent", "NavajaSuiza/${Actualizacion.VERSION_ACTUAL}")
                check(con.responseCode in 200..299) { "HTTP ${con.responseCode}" }
                con.inputStream.use { entrada ->
                    destino.outputStream().use { salida -> entrada.copyTo(salida) }
                }
                // Verificación de integridad: tamaño y, si viene, digest SHA-256
                if (release.tamanoApk != null && destino.length() != release.tamanoApk)
                    error("tamaño no coincide (${destino.length()} de ${release.tamanoApk})")
                val digest = release.digestApk
                if (digest != null && digest.startsWith("sha256:", ignoreCase = true)) {
                    val hash = MessageDigest.getInstance("SHA-256")
                        .digest(destino.readBytes()).joinToString("") { "%02x".format(it) }
                    if (!hash.equals(digest.substringAfter(":"), ignoreCase = true))
                        error("el hash del APK no coincide")
                }
                true
            }
            runOnUiThread {
                if (ok.isSuccess) {
                    progreso.text = "Descarga verificada. Abriendo el instalador…"
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(ApkProvider.uri(), "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    grantUriPermission("com.android.packageinstaller", ApkProvider.uri(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    runCatching { startActivity(intent) }.onFailure {
                        progreso.text = "⚠️ No se pudo abrir el instalador: ${it.message}"
                    }
                } else {
                    progreso.text = "⚠️ No se pudo descargar la actualización: " +
                        (ok.exceptionOrNull()?.message ?: "error desconocido") +
                        ". Inténtalo de nuevo con buena conexión."
                }
            }
        }
    }

    private fun copiarDiagnostico() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("diagnostico", diagnosticoActual.joinToString("\n")))
        Toast.makeText(this, "Diagnóstico copiado. Pégaselo a Titi en el chat.", Toast.LENGTH_LONG).show()
    }

    private fun mostrar(contenedor: LinearLayout, lectura: Lectura, demo: Boolean) {
        contenedor.removeAllViews()
        diagnosticoActual = lectura.diagnostico
        val s = lectura.salud
        if (demo) contenedor.addView(texto("🧪 MODO DEMOSTRACIÓN — datos de ejemplo inventados", Color.parseColor("#FBBF24")))
        contenedor.addView(tarjeta(listOf(
            texto("Salud de tu Internet", acento),
            titulo(s.semaforo(), 22f),
            texto("Internet: " + when (s.internetOk) { true -> "conectado ✅"; false -> "sin conexión ❌"; null -> "sin dato" }),
            texto("Fibra recibida (RX): " + (s.rxDbm?.let { "%.1f dBm".format(it) } ?: "sin dato") +
                "  ·  enviada (TX): " + (s.txDbm?.let { "%.1f dBm".format(it) } ?: "sin dato")),
            texto("Lo normal en RX es entre −8 y −25 dBm. Más cerca de cero, mejor.", suave, 13f),
            texto("Tiempo encendido: " + (s.uptime ?: "sin dato")),
            texto("Sesión de Internet: " + (s.sesionPppoe ?: "sin dato")),
            texto("Errores: " + (s.errores ?: "sin dato")),
            texto("Modelo: " + (s.modelo ?: "Nokia G-1425G-A"))
        )))
        val activos = lectura.dispositivos.count { it.activo }
        val vistas = mutableListOf<View>(texto("Dispositivos ($activos activos de ${lectura.dispositivos.size})", acento))
        if (lectura.dispositivos.isEmpty()) vistas.add(texto("No se reconoció la lista de dispositivos.", suave))
        for (d in lectura.dispositivos) {
            vistas.add(texto(
                (if (d.activo) "🟢 " else "⚪ ") + d.nombre + " · " + d.tipo + " · " + d.banda +
                    (d.ip?.let { " · $it" } ?: "") + if (d.activo) "" else " · inactivo",
                if (d.activo) texto else suave, 15f
            ))
        }
        contenedor.addView(tarjeta(vistas))
        contenedor.addView(boton("Copiar diagnóstico para Titi") { copiarDiagnostico() })
        if (!demo) {
            val fecha = SimpleDateFormat("dd/MM HH:mm", Locale("es", "MX")).format(Date())
            store.guardarHistorial("$fecha · RX ${s.rxDbm?.let { "%.1f".format(it) } ?: "?"} dBm · $activos dispositivos activos")
        }
    }
}
