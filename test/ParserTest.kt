package com.josue.navajasuiza

fun afirmar(cond: Boolean, nombre: String) {
    if (!cond) throw AssertionError("FALLO: $nombre")
    println("ok - $nombre")
}

fun main() {
    val estado = """
        <html><body><h1>GPON Home Gateway G-1425G-A</h1>
        <table>
        <tr><td>Estado WAN</td><td>Conectado</td></tr>
        <tr><td>Potencia recibida RX</td><td>-16.62 dBm</td></tr>
        <tr><td>Potencia enviada TX</td><td>2.32 dBm</td></tr>
        <tr><td>Tiempo de actividad</td><td>7 días, 6 h</td></tr>
        <tr><td>Errores</td><td>0</td></tr>
        </table></body></html>
    """.trimIndent()
    val s = Parser.salud(listOf(estado))
    afirmar(s.internetOk == true, "internet conectado")
    afirmar(s.rxDbm == -16.62, "RX parseado")
    afirmar(s.txDbm == 2.32, "TX parseado")
    afirmar(s.semaforo().contains("sana"), "semáforo verde")
    afirmar(Parser.salud(listOf("<p>RX -29.5 dBm</p>")).semaforo().contains("débil"), "semáforo rojo")
    afirmar(Parser.salud(listOf("<p>sin datos</p>")).rxDbm == null, "sin dato RX")

    val dispositivos = """
        <table>
        <tr><td>Nombre</td><td>IP</td><td>Interfaz</td><td>Estado</td></tr>
        <tr><td>Telefono-Ejemplo</td><td>192.168.1.120</td><td>SSID5 5 GHz</td><td>Activo</td></tr>
        <tr><td>TV-Ejemplo</td><td>192.168.1.121</td><td>SSID1 2.4 GHz</td><td>Inactivo</td></tr>
        <tr><td>Deco-Ejemplo</td><td>192.168.1.252</td><td>Ethernet LAN1</td><td>Activo</td></tr>
        </table>
    """.trimIndent()
    val lista = Parser.dispositivos(listOf(dispositivos))
    afirmar(lista.size == 3, "3 dispositivos")
    afirmar(lista.first { it.nombre == "Telefono-Ejemplo" }.banda == "5 GHz", "banda 5 GHz")
    afirmar(!lista.first { it.nombre == "TV-Ejemplo" }.activo, "TV inactiva")
    afirmar(lista.first { it.nombre == "Deco-Ejemplo" }.banda == "Cable", "cable")

    val login = """<form action="/login.cgi" method="post">
        <input type="hidden" name="token" value="abc">
        <input type="text" name="user">
        <input type="password" name="pass">
        </form>"""
    val f = Parser.formularioLogin(login)
    afirmar(f != null && f.accion == "/login.cgi" && f.campoUsuario == "user" && f.campoContrasena == "pass", "formulario login")
    afirmar(f!!.ocultos["token"] == "abc", "campo oculto")
    afirmar(Parser.pareceLogin(login), "parece login")
    afirmar(!Parser.pareceLogin(estado), "estado no parece login")
    println("TODAS LAS PRUEBAS PASARON")
}
