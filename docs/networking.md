# Redes

## Propiedad de HTTP

`server.clj` inicia http-kit con middleware Ring de archivos, tipo de contenido y
HEAD. `make-handler` sirve solo el directorio público seleccionado, enruta
`GET /health` a `ok` en UTF-8 y devuelve 404 para archivos inexistentes y rutas no
soportadas. `parse-options` valida un host no vacío y un puerto CLI en 1–65535. El
`start!` programático acepta el puerto 0 para pruebas efímeras aisladas; `stop!`
espera al apagado para que el mismo puerto pueda volver a enlazarse.

Usa [Desarrollo](development.md#ejecutar-la-arena-compartida) para los comandos de
compilación, servidor, observador de cambios y Tailscale. Un `/health` saludable
no garantiza que `/js/main.js` exista, que un navegador haya iniciado ni que el
juego esté conectado. Una solicitud desde el mismo host no demuestra acceso remoto.

El ejecutor JVM descubre espacios de nombres de prueba `.clj`/`.cljc`, usa esperas
HTTP acotadas y raíces públicas temporales aisladas, y apaga los agentes al
terminar. Las pruebas de cliente en Node siguen ejecutándose con `just test`. El
contrato WebSocket descrito abajo transporta diagnósticos y juego autoritativo.

## Límite WebSocket EDN

`GET /ws` actualiza a WebSocket o devuelve 426. El servidor envía `{:type :ready}`;
el cliente envía exactamente `{:type :ping}` y recibe `{:type :pong}`. Se decodifica
exactamente un valor EDN usando el lector EDN, sin evaluación. Los errores son mapas
exactos `{:type :error :code ...}`: `:invalid-edn` por fallos de decodificación o
múltiples valores, `:invalid-message` por formas mal construidas o tramas binarias,
y `:unsupported-type` por tipos de mensaje keyword no implementados. Las acciones
internas de ingreso, tick y salida no son comandos del contrato de mensajes. Un
mensaje rechazado no afecta la siguiente trama válida.

`transport/websocket-url` deriva `/ws` a partir del origen de la página, cambiando
HTTP a WS y HTTPS a WSS. Un parámetro de consulta HTTP(S) `server` selecciona otro
origen. Las [instrucciones de desarrollo con el servidor de juego](development.md#desarrollo-con-el-servidor-de-juego)
seleccionan el servidor de juego mientras el observador de cambios sirve los
recursos por separado. El observador de cambios no tiene WebSocket de juego; sin el
parámetro `server`, recurre al modo local.

`init` inicia el transporte; `stop!` desconecta los callbacks y cierra su socket
propio. Los callbacks verifican la identidad de su socket. Ante un fallo, el modo
de combate local sigue siendo jugable. No existe reconexión automática. Una conexión
OPEN admitida pasa a usar el reloj del servidor; las instantáneas proporcionan el
renderizado compartido.

## Admisión serializada

`room/initial-room` contiene los campos privados `:members` y `:next-player-number`.
`apply-room-message` acepta mapas confiables exactos de join, input, tick y leave.
Un ingreso es `{:type :join :connection-token ...}`. Su resultado puro es un sobre
`{:room next-room :effects [...]}`. Se asigna un keyword libre de la paleta con una
identidad monótona `:player-N`; la quinta conexión recibe exactamente
`{:type :room-full}` sin modificar la sala. Un token duplicado conserva su
identidad original y emite esa respuesta capturada.

`make-room` posee un único agente de Clojure. `enqueue-room-message!` serializa las
acciones con `send`; su watch entrega los efectos después de confirmar el nuevo
sobre. El servidor asocia tokens `Object` privados nuevos a los canales; ni el
token ni lo que afirme el cliente determinan un ID elegido por red. Cada servidor
crea su propia sala.

La identidad enviada por red es exactamente
`{:type :identity :player-id :player-N :color :cyan}` con uno de
`:cyan/:crimson/:amber/:green`. El navegador muestra ID y color. El cierre del
socket o la expiración del latido encolan una limpieza atómica de salida. Las
identidades aceptadas poseen registros de jugador en espera como se describe a
continuación.

## Admisión y datos del mundo

La sala comienza con las plataformas compartidas y un mapa `:players` vacío, no con
los cuatro jugadores de prueba locales. `spawn-config` asocia los keywords de la
paleta con el color de relleno del cuerpo y los puntos de reaparición
`(340,160)/(380,160)/(420,160)/(460,160)`. `make-spawn-player` delega en la fábrica
compartida, incluyendo bloqueo inicial, orientación, salto/bajada, porcentaje,
secuencias y enfriamiento de cuerpo a cuerpo, movimiento retenido, vidas/ciclo de
vida y punto de reaparición guardado.

La misma transición de admisión inserta el miembro, el cuerpo bajo ese ID y
`protocol/neutral-input` en `:inputs-by-player`. Una admisión duplicada conserva
todo el estado existente del cuerpo y de entrada. Un rechazo por sala llena no
inserta nada. El mundo está compuesto por datos serializables; los tokens privados
de canal pertenecen solo a la membresía y a los destinatarios de entrega capturados.
`match/add-player` envuelve el registro de fábrica en estado de espera con cero
vidas y temporizadores en cero. La segunda admisión inicia una cuenta regresiva;
los ingresos tardíos permanecen como observadores fuera de la lista congelada de contendientes. Las transiciones de fase de partida y el juego en curso comparten
el mismo planificador del servidor a 40 Hz.

## Entrada asociada a la conexión

El navegador envía exactamente `{:type :input :horizontal -1|0|1 :jump? boolean
:drop? boolean :attack? boolean :dash? boolean :antiknockback? boolean
:recover? boolean :grenade? boolean :nova? boolean}` en eventos de control nuevos,
sin esperar a RAF. Las cinco banderas de habilidades son intenciones desde Shift
(cualquiera de las dos teclas), Q, E, R y F; no llevan valores de efecto. Nunca envía una identidad ni un token de
conexión. Antes de la admisión, el transporte fusiona la dirección más reciente y
combina con OR las acciones puntuales pendientes. Cerrar o reemplazar el socket
limpia este búfer.

El servidor adjunta su token privado de conexión. `apply-room-message` resuelve a
ese miembro y fusiona solo su entrada; no mueve el mundo. Una liberación neutra
conserva una intención ya capturada de salto, bajada, ataque o habilidad hasta que
la simulación la consume para un contendiente activo durante una partida en curso. Los registros en
espera, observador, reaparición, eliminado y finalizado descartan nuevas acciones
puntuales de inmediato. La repetición automática del teclado no envía acciones
adicionales; ambas teclas Shift comparten una sola pulsación, y las combinaciones
con Ctrl/Meta/Alt siguen siendo atajos del navegador. Al perder el foco (`blur`) se
envía movimiento neutro de inmediato. Solo el respaldo desconectado ejecuta física
local.

## Reloj autoritativo

`room/tick-seconds` es 0.025. Las acciones confiables exactas `{:type :tick}` llaman
una vez a `match/step` con `:inputs-by-player`, incrementan `:tick`, consumen las
banderas puntuales y conservan la dirección. Las acciones de entrada e ingreso
comparten la misma cola del agente. `ticker/make-driver` admite a lo sumo un tick
pendiente; los pulsos sobrecargados se descartan sin recuperación acumulada, de modo
que la sobrecarga ralentiza el tiempo de simulación. Su planificador daemon propio
se detiene antes de liberar el identificador HTTP.

`transport/connected?` requiere un socket OPEN y admisión aceptada. El cliente
mantiene RAF y el dibujo, pero descarta el tiempo transcurrido en modo conectado y
las copias locales de acciones. Una transición entre propiedad local y autoritativa
reinicia el tiempo fraccional. La vista admitida renderiza instantáneas confirmadas.

## Instantáneas confirmadas

Cada tick con miembros captura un efecto con `:connection-tokens` y un mensaje
exacto `{:type :snapshot :tick n :world ...}` proveniente de la misma sala
siguiente. Solo cruzan la red los datos del mundo: exactamente `:blast-bounds`,
`:platforms`, `:players`, `:projectiles`, `:next-event-id` y `:match`, validados
con claves de registro exactas, campos numéricos finitos, IDs de plataforma únicos
e identidades válidas de jugador, plataforma de bajada, objetivo y proyectil. Los tokens privados
permanecen en los metadatos de entrega.

El watch posterior a la confirmación envía las instantáneas a
`publication/publish!`. Su cola acotada de un solo elemento reemplaza una
instantánea pendiente más antigua; el trabajador de publicación codifica una vez y
difunde fuera de la cola de la sala. Un envío lento no puede bloquear la física. El
ticker y el publicador se detienen junto con su propio identificador de servidor.

El transporte acepta instantáneas solo para su socket actual OPEN y aceptado, con
el jugador asignado presente y un tick mayor que el último tick aceptado. `client`
instala el valor de inmediato. Cada RAF pasa un mismo mundo capturado tanto al
Canvas como al panel. No se añade interpolación ni predicción local. Al cerrarse,
se restaura el mundo local separado que estaba guardado; nunca simula un mundo de
red ni reproduce el intervalo conectado.

## Rechazo por sala llena

Un quinto ingreso no altera ningún jugador aceptado ni el contador de asignación.
El navegador muestra «La sala está llena; el juego continúa en modo local.», limpia
la identidad, la instantánea y la entrada en búfer, y cierra el socket no aceptado.
Los callbacks tardíos no pueden reemplazar este aviso terminal. Solo un nuevo
`start!` explícito o recargar la página inicia un nuevo intento; no existe bucle de
reintento.

## Salida y comprobación de actividad

Cada socket posee una compuerta de retiro idempotente. El cierre y la expiración
eliminan su asociación de canal, dan de baja el latido y encolan un `:leave`
confiable una sola vez. `apply-room-message` elimina el miembro, el cuerpo y la
entrada pendiente de forma atómica; los tokens desconocidos o retirados no cambian
nada. Un color liberado puede reutilizarse, pero el siguiente ID de jugador siempre
es mayor. La entrada que llega tras el retiro se ignora.

El latido usa Ping/Pong de control de WebSocket, independiente de los diagnósticos
EDN y del tiempo de simulación de 25 ms. Un daemon emite pulsos cada 5 segundos.
Un límite monótono de 15 segundos acepta solo el desafío coincidente actual antes
de expirar; las entradas y el `:ping` EDN no pueden renovarlo. La expiración retira
la propiedad de juego incluso si falla la entrega de
`{:type :error :code :connection-timeout}`. Un navegador que responde conserva el
aviso de expiración en español, limpia los datos de sesión, solicita el cierre y
restaura el modo local. Las respuestas Pong de control del navegador son automáticas.

El apagado del servidor detiene el ticker, el latido y la publicación, cierra sus
canales HTTP y luego espera la limpieza encolada de la sala. Las pruebas usan
servidores efímeros propios; desconectar físicamente un dispositivo sigue siendo
una verificación manual separada.

## Sesiones de conexión nuevas

Cada `start!` descarta el socket anterior, callbacks, identidad, entrada pendiente
y tick de instantánea. Los callbacks también comparan su socket capturado contra el
actual, de modo que incluso un callback tardío retenido no puede alterar a su
reemplazo. `stop!` no reconecta automáticamente.

Las cookies y pestañas no son credenciales de identidad. Una recarga es un ingreso
ordinario: puede ser rechazada mientras la limpieza anterior está pendiente, y
recibe un ID mayor y estado fresco de fábrica tras liberarse un espacio. La
reutilización de un color no restaura porcentaje, movimiento, golpe, entrada ni
estado de instantánea anteriores. El tick de la sala continúa a través de ingresos
y salidas en lugar de reiniciarse para una sesión individual.

## Instantáneas de ciclo de vida

El esquema del jugador incluye `:stocks` (entero 0–3), `:lifecycle`
(`:waiting`, `:active`, `:respawning` o `:eliminated`), `:spawn-x/:spawn-y` finitos y temporizadores
finitos `:respawn-seconds-left` (0–3) / `:protection-seconds-left` (0–2). Los
jugadores activos tienen vidas y no tienen cuenta regresiva de reaparición. Los
registros en reaparición tienen vidas y no tienen protección; los registros
eliminados tienen cero vidas y temporizadores en cero. El estado de Dash es
`:dash-ticks-left` (entero 0–8, distinto de cero solo para cuerpos activos),
`:dash-cooldown-left` (finito 0–2.5) y `:dash-stopped?` (verdadero solo durante un
Dash activo). El estado de Q es `:antiknockback-seconds-left` (finito 0–5, distinto
de cero solo para cuerpos activos), `:antiknockback-cooldown-left` (finito 0–10) y
`:antiknockback-buffered?` (verdadero solo durante un Dash activo). El estado de E
es `:recover-cooldown-left` (finito 0–12) y `:recover-buffered?` (verdadero solo
durante un Dash activo). El estado de granada es `:grenade-cooldown-left` (finito
0–13). La carga de Nova es `:nova-charge` (finito 0–100, requerido en `0` en
`:waiting`) y la preparación es `:nova-windup-ticks-left` (entero 0–10, distinto de
cero solo para cuerpos activos). El estado de borde es `:ledge-side` (`nil`, `:left`
o `:right`), `:ledge-hang-ticks-left` (entero 0–40), `:ledge-climb-ticks-left`
(entero 0–8, mutuamente excluyente con los ticks de colgado; ambos `0` cuando
`:ledge-side` es `nil` o el cuerpo está inactivo) y `:ledge-grab-available?`
(booleano, `false` mientras se está en un borde).
El historial de atribución de golpes es `:last-hit-by` y `:last-hit-tick` (o ambos
`nil`, o un ID de contendiente distinto de la víctima con un tick entero no
negativo `<= :simulation-tick` en un jugador que no está en espera).
Los porcentajes son números finitos no negativos y pueden ser fraccionales. Ni la
pérdida de vidas ni la eliminación retiran la membresía o la entrega de
instantáneas. Solo el retiro del socket elimina el registro del cuerpo y libera su
color.

## Instantáneas públicas de partida

Los campos exactos del mundo son `:blast-bounds`, `:platforms`, `:players`,
`:projectiles`, `:next-event-id` (entero seguro positivo) y `:match`.
La lista de `:projectiles` activos debe estar vacía, y los estados activos
`:nova-windup-ticks-left` y `:ledge-side` deben ser `0`/`nil` fuera de `:running`
(incluyendo `:waiting`, `:countdown` y `:finished`). En `:running`, cada proyectil
tiene los campos exactos `:id` (entero seguro positivo estrictamente menor que
`:next-event-id`), `:kind` (`:grenade`), `:owner-id` (ID de contendiente activo sin
abandono), `:x`, `:y`, `:vx`, `:vy` finitos, `:radius` (`6`) y
`:lifetime-seconds-left` (`0 < life <= 1.5`), con `:id` únicos y a lo sumo una
granada activa por dueño.
`:match` valida `:simulation-tick` (entero seguro no negativo, `0` en
`:waiting`/`:countdown`), `:eliminations` y `:self-falls` por contendiente (enteros
seguros no negativos) y valores capturados coincidentes en `:standings`.
Consulta [Partidas](matches.md) para el contrato exacto de fase, lista de contendientes y
resultado. Los registros en espera conservan la propiedad en las instantáneas con
cero vidas, mientras que los contendientes eliminados permanecen en la lista de contendientes
fija. Un contendiente que abandonó puede sobrevivir a su registro de jugador retirado; por lo tanto, un ganador confirmado puede estar desconectado.
El reinicio conserva los IDs/colores actuales y los ticks de sala crecientes de
forma monótona, limpia la lista de contendientes y el resultado anteriores y admite a los
observadores actuales en el siguiente inicio. Ningún mensaje del cliente puede
elegir fase, ganadores, relojes ni reiniciar una partida.

## Diagnóstico en el navegador

El estado de conexión indica el modo local o compartido y la URL WebSocket de juego
intentada. El modo compartido requiere un socket OPEN y admisión aceptada; una
etiqueta de error nunca transfiere la propiedad del reloj. El análisis de
direcciones, la construcción del WebSocket, los eventos de red, los fallos de
envío, el EDN ilegible, las formas de servidor inválidas y los errores tipados del
servidor tienen mensajes diferenciados en español. Los errores de red del navegador
no identifican una causa específica del fallo.

Solo las respuestas aceptadas y las instantáneas aplicables más recientes limpian
los errores transitorios. Las instantáneas ignoradas no los ocultan. El cierre
conserva el endpoint, el último error y el código o motivo de cierre disponible,
mientras retira la propiedad ordinaria de la sesión. El rechazo por sala llena y la
expiración permanecen terminales hasta una nueva sesión explícita. Reemplazar un
socket descarta sus diagnósticos e ignora sus callbacks tardíos.
