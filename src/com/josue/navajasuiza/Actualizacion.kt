package com.josue.navajasuiza

/** Lógica pura del actualizador (sin Android): versiones y parseo del Release de GitHub. */
object Actualizacion {

    const val VERSION_ACTUAL = "0.1.1-fase1"
    const val URL_ULTIMO_RELEASE =
        "https://api.github.com/repos/josue5793/navaja-suiza/releases/latest"

    data class Release(
        val tag: String,
        val notas: String,
        val urlApk: String?,
        val tamanoApk: Long?,
        val digestApk: String? // p. ej. "sha256:abc…" si la API lo trae
    )

    /** Partes numéricas de una versión: "v0.1.1-fase1" -> [0,1,1]. */
    fun partes(version: String): List<Int> =
        version.trim().removePrefix("v").removePrefix("V")
            .substringBefore("-").substringBefore("+")
            .split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }

    /** >0 si a es más nueva que b, <0 si es más vieja, 0 si son iguales. */
    fun comparar(a: String, b: String): Int {
        val pa = partes(a); val pb = partes(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = (pa.getOrElse(i) { 0 }) - (pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    fun esNueva(tag: String, instalada: String = VERSION_ACTUAL): Boolean =
        comparar(tag, instalada) > 0

    private fun desescaparJson(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'u' -> {
                        val hex = s.substring(i + 2, minOf(i + 6, s.length))
                        sb.append(hex.toIntOrNull(16)?.toChar() ?: '?'); i += 6
                    }
                    else -> { sb.append(n); i += 2 }
                }
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    private fun campoTexto(json: String, campo: String): String? =
        Regex("\"$campo\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            .find(json)?.groupValues?.get(1)?.let { desescaparJson(it) }

    /** Extrae tag, notas y el asset .apk de la respuesta de la API de GitHub. */
    fun parsearRelease(json: String): Release? {
        val tag = campoTexto(json, "tag_name") ?: return null
        val notas = campoTexto(json, "body") ?: ""
        // Cada asset es un objeto; buscamos el que termina en .apk
        var urlApk: String? = null
        var tamano: Long? = null
        var digest: String? = null
        val assetsIdx = json.indexOf("\"assets\"")
        val zona = if (assetsIdx >= 0) json.substring(assetsIdx) else json
        for (m in Regex("\"browser_download_url\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").findAll(zona)) {
            val url = desescaparJson(m.groupValues[1])
            if (!url.lowercase().endsWith(".apk")) continue
            urlApk = url
            // size y digest del mismo asset: buscar hacia atrás desde la URL
            val antes = zona.substring(maxOf(0, m.range.first - 1200), m.range.first)
            tamano = Regex("\"size\"\\s*:\\s*(\\d+)").findAll(antes).lastOrNull()
                ?.groupValues?.get(1)?.toLongOrNull()
            digest = Regex("\"digest\"\\s*:\\s*\"([^\"]+)\"").findAll(antes).lastOrNull()
                ?.groupValues?.get(1)
                ?: Regex("\"digest\"\\s*:\\s*\"([^\"]+)\"")
                    .find(zona.substring(m.range.last, minOf(zona.length, m.range.last + 600)))
                    ?.groupValues?.get(1)
            break
        }
        return Release(tag, notas, urlApk, tamano, digest)
    }
}
