# Navaja Suiza — Plan de Fase 1

Fecha: 17 de diciembre de 2026
Estado: planeación aprobada en conversación; construcción por autorizar por hitos.

## Meta

**Fase 1 concluida** cuando Josué abra la app en su casa y, en pocos segundos,
vea si su Internet está sano, cuántos dispositivos hay conectados y en qué banda,
sin entrar al panel del módem y sin que la app modifique nada.

## Alcance

### Entra

1. **Perfil «Casa»**: dirección del módem (192.168.1.254), usuario y contraseña
   guardados cifrados en el teléfono (almacén seguro de Android), app protegida
   con huella o PIN.
2. **Conexión automática** estando en el WiFi de casa: inicio de sesión en el
   panel del Nokia G-1425G-A, sesión con cookies, reintento claro si expira.
3. **Tablero de salud**: estado de Internet, nivel óptico RX/TX con semáforo y
   explicación en palabras simples, tiempo encendido, última reconexión
   (sesión PPPoE), errores WAN/LAN.
4. **Dispositivos conectados**: nombre, tipo inferido, banda (2.4 / 5 / cable),
   IP local y estado activo/inactivo, con actualización manual.
5. **Historial local**: cada apertura guarda una foto de los datos (salud y
   conteos) para ver tendencia de fibra y reconexiones.
6. **Fuera de casa**: mensaje claro de «no estás en la red de Casa», sin errores feos.

### No entra (fases siguientes)

- Fase 2: aviso de dispositivo nuevo en segundo plano.
- Fase 3: acciones (reinicio manual y programado, canal automático,
  band steering, red de invitados).
- Perfil Escuela y adaptadores de otros modelos, cuando se conozca el equipo.
- Acceso remoto desde fuera (VPN o puente), solo si algún día se necesita.

## Arquitectura

- **Android nativo en Kotlin**, aprovechando la experiencia de auditor-wifi.
- **Adaptador por modelo**: interfaz común `ModemAdapter` (conectar, salud,
  dispositivos) y primera implementación `NokiaG1425GAdapter` que habla con el
  panel web interno (login + lectura de páginas/datos). Sin API oficial: el
  TR-069 lo controla Telmex.
- **Perfiles por sitio** desde el diseño, aunque la Fase 1 solo use «Casa»:
  nombre, dirección, credenciales cifradas y modelo.
- **Seguridad**: credenciales solo en el teléfono, cifradas con el almacén
  seguro de Android; bloqueo de app con huella/PIN; nada sale a la nube;
  solo lectura en Fase 1 (ninguna petición que modifique el módem).

## Construcción por hitos

1. **Esqueleto y perfil**: proyecto Android, pantalla de perfil Casa, guardado
   seguro de credenciales y bloqueo con huella/PIN.
2. **Adaptador Nokia, conexión**: login contra el panel, manejo de sesión y
   errores (contraseña mala, módem inalcanzable, fuera de red).
3. **Tablero de salud**: lectura y presentación de fibra, uptime, reconexión
   y errores, con semáforo y textos simples.
4. **Dispositivos**: lectura de la lista, tipo inferido, banda, activo/inactivo
   y actualización manual.
5. **Historial local**: guardado de fotos de datos y vista de tendencia simple.
6. **Pulido**: estados vacíos, mensajes de error claros, icono y nombre.

Cada hito se prueba en casa de Josué antes de pasar al siguiente, igual que en
gestión escolar: rama por hito o por fase, Josué revisa y aprueba.

## Pruebas

### Automáticas / en la máquina de Titi

- Pruebas unitarias del adaptador con respuestas guardadas del panel
  (fixtures sin datos personales): login correcto/incorrecto, parseo de salud,
  parseo de dispositivos, niveles ópticos en rangos verde/amarillo/rojo.
- Compilación del APK y revisión de que no haya credenciales ni datos reales
  en el código o en los fixtures.

### Manuales en casa de Josué

1. Primera apertura: crear perfil Casa, guardar credenciales, salir y volver
   a entrar con huella/PIN sin teclear la contraseña del módem.
2. Tablero: comparar nivel óptico, uptime y reconexión contra el panel web;
   deben coincidir.
3. Dispositivos: comparar la lista contra el panel (activos, bandas, nombres);
   conectar y desconectar un teléfono y actualizar.
4. Fuera de red: abrir la app con datos móviles o en otra WiFi; debe decir que
   no está en la red de Casa, sin colgarse.
5. Contraseña mala a propósito en un perfil de prueba: error claro, sin bloqueo
   del módem.
6. Historial: abrir la app dos días seguidos y ver ambas fotos guardadas.

### Criterios de aceptación (Fase 1 concluida)

- [ ] La app conecta sola en casa y muestra salud y dispositivos correctos
      contra el panel, en pocos segundos.
- [ ] Ninguna acción de la app modifica el módem (solo lectura verificada).
- [ ] Credenciales cifradas en el teléfono y app con huella/PIN.
- [ ] Fuera de casa, mensaje claro y sin fallos.
- [ ] Historial local guardando fotos de datos.
- [ ] Josué la usa una semana sin necesitar entrar al panel para consultar.

## Riesgos conocidos

- **Firmware**: si Telmex actualiza el módem y cambia el panel, el adaptador
  puede romperse hasta ajustarlo. Mitigación: fixtures y parseo tolerante.
- **Sesión del panel**: el módem es lento (5–15 s por página); la app debe
  mostrar progreso y cachear la última lectura.
- **MAC aleatoria y nombres genéricos**: algunos dispositivos se verán como
  desconocidos; la Fase 1 solo los muestra, no los juzga.
