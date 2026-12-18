# Navaja Suiza

App Android para administrar módems y redes locales: salud de la fibra,
dispositivos conectados, avisos y reinicio programado. Perfiles por sitio
y adaptadores por modelo.

## Fase 1 (solo lectura)

Perfil «Casa» para Nokia G-1425G-A (Infinitum/Telmex): tablero de salud con
semáforo de fibra, dispositivos por banda, historial local y modo demostración.
La app no modifica nada en el módem. Plan completo en `docs/plan-fase-1.md`.

## Compilar

Requisitos: JDK 17, Kotlin compiler y Android SDK 34 en `~/workspace/.tools`.
`./build.sh` corre las pruebas de parseo y genera `build/Navaja-Suiza-fase1.apk`
(firma de desarrollo para el primer lanzamiento).

## Seguridad

Las credenciales del módem se guardan cifradas con el almacén seguro de
Android y nunca salen del teléfono. Bloqueo opcional con PIN.
