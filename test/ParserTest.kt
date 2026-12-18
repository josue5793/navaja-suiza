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
    // --- Login real del Nokia: form action="javascript:submit();" campos name/pswd ---
    val loginNokia = """<html><head><title>Terminal Óptica</title>
        <script src="/js/login.js"></script>
        <script>var x = 1;</script></head><body>
        <form action="javascript:submit();" method="post">
        <input type="text" name="name" value="TELMEX">
        <input type="password" name="pswd">
        <input type="button" value="Acceso" onclick="submit()">
        </form></body></html>"""
    val fn = Parser.formularioLogin(loginNokia)
    afirmar(fn != null && fn.campoUsuario == "name" && fn.campoContrasena == "pswd", "campos name/pswd")
    afirmar(Parser.pareceLogin(loginNokia), "login Terminal Óptica")
    afirmar(Parser.scriptsEn(loginNokia) == listOf("/js/login.js"), "scripts externos")
    afirmar(Parser.scriptsEnLinea(loginNokia).size == 1, "script en línea")
    afirmar(!Parser.pareceAutenticado(loginNokia), "login no autenticado")
    afirmar(Parser.pareceAutenticado("<frame src=\"/device_status.cgi\">"), "autenticado CGI")

    val jsMd5 = """function submit() {
        var f = document.forms[0];
        f.pswd.value = hex_md5(f.pswd.value);
        f.action = "/login.cgi";
        f.submit();
    }"""
    val plan1 = Parser.analizarSubmit(listOf(jsMd5))
    afirmar(plan1.destino == "/login.cgi", "destino desde submit()")
    afirmar(plan1.transformacion == "md5", "transformación md5")

    val jsPlano = "function submit(){ document.forms[0].action='main.cgi'; document.forms[0].submit(); }"
    val plan2 = Parser.analizarSubmit(listOf(jsPlano))
    afirmar(plan2.destino == "main.cgi" && plan2.transformacion == "plano", "submit plano")

    val plan3 = Parser.analizarSubmit(listOf("var a=1;"))
    afirmar(plan3.destino == null && plan3.transformacion == "plano", "sin submit()")

    val frag = Parser.sanitizarJs("function submit(){ pswd.value = \"secreto123\"; }")
    afirmar(!frag.contains("secreto123"), "fragmento sanitizado")

    // --- Dispositivos estilo lan_status.cgi?wlan (wlan0/wlan1/eth, sin IP en una fila) ---
    val wlan = """
        <table>
        <tr><td>Nombre</td><td>MAC</td><td>Interfaz</td><td>IP</td><td>Estado</td></tr>
        <tr><td>Telefono-Ejemplo</td><td>AA:BB:CC:DD:EE:01</td><td>wlan1</td><td>192.168.1.120</td><td>Activo</td></tr>
        <tr><td>Camara-Ejemplo</td><td>AA:BB:CC:DD:EE:02</td><td>wlan0</td><td></td><td>Activo</td></tr>
        <tr><td>Deco-Ejemplo</td><td>AA:BB:CC:DD:EE:03</td><td>eth0</td><td>192.168.1.252</td><td>Inactivo</td></tr>
        </table>
    """.trimIndent()
    val listaWlan = Parser.dispositivos(listOf(wlan))
    afirmar(listaWlan.size == 3, "3 dispositivos wlan")
    afirmar(listaWlan.first { it.nombre == "Telefono-Ejemplo" }.banda == "5 GHz", "wlan1 es 5 GHz")
    afirmar(listaWlan.first { it.nombre == "Camara-Ejemplo" }.banda == "2.4 GHz", "wlan0 es 2.4 GHz")
    afirmar(listaWlan.first { it.nombre == "Deco-Ejemplo" }.banda == "Cable", "eth es cable")

    // --- Salud estilo wan_status.cgi?gpon ---
    val gpon = """<table>
        <tr><td>Potencia óptica recibida</td><td>-16.62 dBm</td></tr>
        <tr><td>Potencia óptica transmitida</td><td>2.32 dBm</td></tr>
        <tr><td>Tiempo de funcionamiento</td><td>7 días</td></tr></table>"""
    val sg = Parser.salud(listOf(gpon))
    afirmar(sg.rxDbm == -16.62 && sg.txDbm == 2.32 && sg.uptime == "7 días", "salud GPON")

    // --- Actualizador: comparación de versiones ---
    afirmar(Actualizacion.esNueva("v0.1.1-fase1", "0.1.0-fase1"), "0.1.1 es nueva")
    afirmar(!Actualizacion.esNueva("v0.1.0-fase1", "0.1.0-fase1"), "misma versión")
    afirmar(!Actualizacion.esNueva("v0.1.0-fase1", "0.1.1-fase1"), "versión vieja")
    afirmar(Actualizacion.esNueva("v1.0.0", "0.9.9-fase1"), "1.0.0 es nueva")
    afirmar(Actualizacion.comparar("0.2", "0.10") < 0, "comparación numérica")

    // --- Actualizador: parseo del Release de GitHub ---
    val json = """{"tag_name":"v0.1.1-fase1","name":"Navaja Suiza 0.1.1",
        "body":"Correcciones.\nSegunda línea.",
        "assets":[{"name":"Navaja-Suiza-fase1-0.1.1.apk","size":725000,
        "digest":"sha256:abcdef",
        "browser_download_url":"https://github.com/josue5793/navaja-suiza/releases/download/v0.1.1-fase1/Navaja-Suiza-fase1-0.1.1.apk"},
        {"name":"Source code (zip)","browser_download_url":"https://github.com/x/y/archive.zip"}]}"""
    val rel = Actualizacion.parsearRelease(json)
    afirmar(rel != null && rel.tag == "v0.1.1-fase1", "tag del release")
    afirmar(rel!!.urlApk!!.endsWith(".apk"), "url del apk")
    afirmar(rel.tamanoApk == 725000L, "tamaño del apk")
    afirmar(rel.digestApk == "sha256:abcdef", "digest del apk")
    afirmar(rel.notas.contains("Segunda línea"), "notas del release")
    afirmar(Actualizacion.parsearRelease("{}") == null, "json sin tag")


    // --- Login cifrado Nokia: crypto_page + pubkey + submit() completo ---
    val jsCifrado = """
        var pubkey = "-----BEGIN PUBLIC KEY-----MIIBIjANBg==-----END PUBLIC KEY-----";
        function submit() {
            var username = $(":input[id=username]").val();
            var password = $(":input[id=password]").val();
            var nonce = "NONCESECRETO123";
            var token = "TOKENSECRETO456";
            var postdata = '&username=' + username + '&password=' + password +
                '&csrf_token=' + token + '&nonce=' + nonce;
            var encryptdata = crypto_page.encrypt_post_data(pubkey, postdata);
            $.ajax({ url: '/login.cgi', type: 'POST', data: encryptdata });
        }
    """.trimIndent()
    val planCifrado = Parser.analizarSubmit(listOf(jsCifrado))
    afirmar(planCifrado.destino == "/login.cgi", "destino login cifrado")
    afirmar(planCifrado.transformacion == "cifrado", "transformación cifrado detectada")
    afirmar(planCifrado.submitCompleto.contains("encrypt_post_data"), "submit completo incluido")
    afirmar(!planCifrado.submitCompleto.contains("NONCESECRETO123"), "nonce redactado")
    afirmar(!planCifrado.submitCompleto.contains("TOKENSECRETO456"), "token redactado")
    afirmar(planCifrado.submitCompleto.contains("'&password=' + password"),
        "concatenación password intacta")
    val pk = Parser.extraerPubkey(listOf(jsCifrado))
    afirmar(pk != null && pk.contains("BEGIN PUBLIC KEY"), "pubkey extraída")
    val pk2 = Parser.extraerPubkey(listOf("var pubkey = 'ABC' + 'DEF';"))
    afirmar(pk2 != null && pk2.contains("ABC") && pk2.contains("DEF"), "pubkey concatenada")
    afirmar(Parser.extraerPubkey(listOf("var x = 1;")) == null, "sin pubkey")
    val cryptoSan = Parser.sanitizarCompleto(
        "var crypto_page = {}; crypto_page.encrypt_post_data = function(k, d) { return d; };")
    afirmar(cryptoSan.contains("encrypt_post_data"), "crypto_page sanitizado conserva código")

    println("TODAS LAS PRUEBAS PASARON")
}
