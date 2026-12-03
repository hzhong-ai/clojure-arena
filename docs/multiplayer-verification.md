# Verificación multijugador

Esta lista de verificación describe las comprobaciones manuales en navegador nativo y en dispositivo remoto.
La evidencia automatizada utiliza sockets de bucle local de la JVM y dobles de navegador en Node; ninguno de los dos
demuestra la apariencia nativa, la pérdida física de red ni el acceso desde otro dispositivo.

## Iniciar un servidor

Sigue [Desarrollo](development.md#ejecutar-la-arena-compartida) para iniciar un único servidor
compartido, los recursos con observador de cambios y la dirección Tailscale del equipo servidor. Todas las páginas
deben apuntar a ese mismo endpoint de juego.

## Lista de verificación de partida compartida

1. Abre una página. Tiene asignado un ID y un color y muestra una fila en espera con cero oportunidades;
   ningún cuerpo cae y no se declara un ganador solitario. Abre una segunda página: ambas muestran
   la misma cuenta regresiva de tres segundos. Ciérrala antes de que termine para cancelarla; vuelve a conectarte
   para obtener una nueva cuenta regresiva completa.
2. Al comenzar, ambos reciben tres oportunidades, 0%, controles con bloqueo inicial y un anillo neutro
   de dos segundos. Espera al aterrizaje y a que expire la protección, luego usa A/D, pulsaciones nuevas de W,
   S sobre un contorno y clic principal dentro de Canvas. Solo responde el jugador asignado a la página
   de origen. Ambas páginas muestran el mismo movimiento y los mismos golpes.
3. Colócate mirando hacia un oponente a menos de 60 px y haz clic. Ambas páginas muestran +10 puntos porcentuales
   y el mismo impulso. Los golpes válidos repetidos requieren 0.25 segundos de simulación.
   La pérdida de foco neutraliza la dirección mantenida; las teclas mantenidas no repiten acciones descartadas.
4. Abre dos páginas más durante la partida en curso. Ocupan ID y colores únicos y aparecen
   como observadores con cero oportunidades y sin cuerpos, sin alterar la lista de contendientes.
   Una quinta conexión conserva su aviso de sala llena y controla su entorno de pruebas local.
5. Mueve un círculo completo fuera de los límites de salida. Ambas páginas muestran una oportunidad
   perdida, ausencia de cuerpo y reaparición de tres segundos. Al volver, verifica 0%, punto de reaparición original, controles bloqueados y un nuevo anillo de dos segundos. Las salidas parciales no descuentan
   una vida; los jugadores protegidos aún pueden caer. Repite hasta la eliminación permanente.
6. Cuando queda un único contendiente elegible, incluido uno en reaparición, se muestra el mismo
   ganador capturado y la clasificación ordenada. Las eliminaciones finales simultáneas terminan en empate.
   Los observadores no pueden ganar. Comprueba que la física finalizada y el reloj en curso se congelen.
7. Cuando el reloj autoritativo llega a cero, verifica que más vidas ganan antes que un menor
   porcentaje, y que los empates exactos en la mejor puntuación terminan en empate. Los golpes y salidas del último tick afectan la clasificación;
   la resolución por último contendiente tiene prioridad. El panel nunca decide localmente.
8. Mantén el resultado durante una pausa entre partidas completa de cinco segundos. Las conexiones actuales,
   incluidos observadores y jugadores eliminados, se reinician en una nueva cuenta regresiva. Verifica
   un nuevo ID de partida, ID y colores de conexión sin cambios y ausencia de movimiento o ataques obsoletos.
   Con menos de dos conexiones actuales la sala queda en espera.
9. Cierra un contendiente en partida. Captúralo como abandono y comprueba que el contendiente
   restante puede ganar. Cerrar un observador no altera la elegibilidad. Al recargar se obtiene
   un nuevo ID mayor; la reutilización de colores nunca revive estado anterior. Un ganador que sale
   después de finalizar sigue visible en el resultado capturado hasta el reinicio.
10. Detén el servidor de juego. Cada página restaura su propio mundo sin conexión. Reinicia
    y recarga explícitamente. Para una pérdida silenciosa de red, verifica que el registro se retire
    tras el plazo del latido (plazo de 15 s, cadencia de sondeo de 5 s), usando la
    misma ruta de abandono que en un cierre ordinario.
11. Desde otro dispositivo, verifica `http://<TAILSCALE_IP>:8082/health` y la página,
    luego repite los controles compartidos y las transiciones de partida. Una respuesta solo desde el equipo servidor
    no demuestra la conectividad de ese dispositivo.

## Límites de la evidencia automatizada

`just check` ejecuta todas las pruebas de la JVM, las pruebas de Node y un build optimizado aislado.
Las pruebas puras cubren los límites exactos de 119/120 para inicio y reaparición, 79/80 para protección, 7199/7200 para el reloj
y 199/200 para la pausa entre partidas, los empates en puntuación y partidas nuevas repetidas.
Las pruebas del agente de sala ejecutan condiciones de carrera de entrada/tick/ingreso/salida en los límites de finalización, reinicio e inicio,
comprobando cada mundo público capturado y cada invariante de propiedad.

Las pruebas de WebSocket controladas en puerto cero comparan instantáneas de estado del mismo tick entre clientes a lo largo de
pérdida de vidas, reaparición/protección completa, victoria por eliminación, admisión de observadores,
victoria por abandono, pausa entre partidas, revancha y empate por límite de tiempo. Controlan estado y tiempo
de prueba confiables; no se expone ningún comando privilegiado de partida a los clientes. Las comprobaciones existentes
conservan cobertura de combate cuerpo a cuerpo con cuatro clientes, rechazo del quinto, publicación diferida, latido,
recarga y limpieza. Los servidores se cierran en `finally`.

Los dobles de Node cubren la propiedad de eventos/RAF, instantáneas de estado sin procesar de espera/cuenta regresiva/resultado,
texto neutro de resultado, un ganador que salió, clasificaciones ordenadas, filas de observadores y
respaldo seguro sin conexión. No inspeccionan píxeles nativos de Canvas, el foco del navegador
ni un segundo dispositivo. La comprobación del build optimizado establece únicamente compatibilidad del compilador.

## Lista de verificación de conexión y propiedad

- Comprueba que el estado indique el modo local o compartido y el endpoint de WebSocket
  intentado. Una página solo con el observador de cambios permanece en modo local. Un parámetro de consulta de servidor inválido informa un
  fallo de configuración; un servidor no disponible informa un error de WebSocket
  sin afirmar una causa no observable de DNS, firewall o TLS.
- Mientras esté aceptada pero a la espera de la primera instantánea de estado, ninguna fila ni cuerpo debe
  reclamar propiedad local. Tras recibirla, `Tú` y la fila actual accesible
  deben seguir al ID asignado, incluso después de reutilizar colores o recargar.
- El rechazo por sala llena y la expiración permanecen visibles tras el cierre. Cuando el
  navegador proporcione código y motivo de cierre, conserva esos detalles. Las tramas malformadas recuperables
  muestran su categoría de error sin alterar la autoridad del servidor; una instantánea de estado más reciente
  y aplicable limpia ese diagnóstico. La inyección de protocolo está cubierta por
  dobles automatizados, no como un control requerido orientado al usuario.
- Tras desconectar o recargar, verifica la identidad separada sin conexión y la nueva
  identidad asignada respectivamente. Las filas de observadores, en reaparición y eliminados conservan
  los marcadores de propiedad, pero no muestran el texto flotante `Tú` mientras sus cuerpos estén ausentes.

La lista de verificación es una guía, no evidencia de una ejecución completada en navegador nativo ni
en dispositivo remoto. Las comprobaciones de sockets de la JVM se ejecutan en el equipo servidor; los dobles de Node y
el compilador del build optimizado no pueden demostrar conectividad ni diseño visual en un dispositivo físico.

## Lista manual de balance

Las regresiones automatizadas de `just check` verifican reglas deterministas, invariantes y
retención del DOM, mientras que el balance de juego en vivo requiere pruebas de juego manuales de 2 y
4 jugadores en navegador sobre el servidor compartido:

- **Tiempo hasta eliminar:** Mide la cadencia de pérdida de vidas en partidas de 2 y 4 jugadores
  para verificar que las partidas de 3 vidas ni se estanquen ni terminen demasiado abruptamente bajo
  el porcentaje acumulado y las herramientas de recuperación.
- **Distancia útil de recuperación:** Prueba la recuperación fuera del escenario hacia las esquinas de `:main`
  con salto aéreo, Dash con `Shift` y agarre/escalada de borde en `:main` (`W`/`S`), confirmando
  que la recuperación sea viable sin permitir estancamiento indefinido en el borde.
- **Tiempo activo de `Q`:** Verifica que `Q` (5 s activo, 10 s de enfriamiento) cree ventanas claras
  para que los oponentes provoquen o castiguen entre usos mientras sigue sumando porcentaje.
- **Usos exitosos de `E`:** Verifica que `E` (30 % de reducción, 12 s de enfriamiento) recompense
  la sincronización a porcentajes altos sin volver inalcanzable la pérdida de vidas.
- **Tasa de impacto de la granada:** Verifica que `R` (13 s de enfriamiento, trayectoria en arco) recompense la puntería y
  el control de zona sin dominar los intercambios cercanos cuerpo a cuerpo.
- **Frecuencia de Nova:** Verifica que `F` (100 de carga, 0.25 s de preparación, cero carga basada en daño)
  se active en momentos cumbre merecidos de la partida en lugar de encadenarse de forma consecutiva.
