# Arquitectura

ClojureScript se encarga de los eventos del navegador y de la presentación. Clojure
gestiona un servidor http-kit, el agente de la sala, el planificador de simulación,
el trabajador de publicación y el planificador de latidos. Las funciones compartidas
en `.cljc` operan sobre valores inmutables; ClojureScript es la implementación de
Clojure para el navegador. Consulta [Redes](networking.md) para el contrato de
mensajes, [Simulación](simulation.md) / [Combate](combat.md) para las reglas de
física y golpes, y [Partidas](matches.md) para la orquestación de fases.

## Propiedad y concurrencia

```mermaid
flowchart TD
    Build[Shadow: compilar recursos públicos] --> HTTP[Ring / http-kit: recursos HTTP y salud]
    HTTP --> Browser[Navegador: Canvas / DOM / RAF]
    Browser --> Events[Eventos nuevos A D W S / Shift Q E R F / clic principal / blur]
    Events --> Transport[Transporte: entrada EDN exacta, sin ID]
    Transport --> Socket[Límite del socket: adjunta token privado]
    Socket -->|join / input / leave| Agent[Un agente de la sala: transiciones puras serializadas]
    Tick[Planificador cada 25 ms: a lo sumo un tick pendiente] -->|tick confiable| Agent
    Agent --> Match[match/step: orquestación de fases]
    Match -->|lista de contendientes en curso| Step[game/step: contendientes elegibles con dt 0.025]
    Step --> Resolve[Captura puntuaciones / reloj / resultado]
    Resolve --> Commit[Sobre confirmado de la sala]
    Match -->|espera / cuenta regresiva / pausa entre partidas| Commit
    Commit --> Watch[Watch: efectos capturados]
    Watch --> Identity[Identidad / respuesta de sala llena a un token]
    Identity --> Browser
    Watch --> Queue[Cola acotada solo con la última instantánea]
    Queue --> Worker[Trabajador de publicación: codifica una sola vez]
    Worker -->|destinatarios capturados| Browser
    Browser --> Validate[Socket actual / mundo exacto / ID propio / tick más reciente]
    Validate --> Visible[Mundo visible]
    Visible --> Frame[Un valor de mundo por RAF: Canvas y panel de jugadores]
    Heartbeat[Ping de control cada 5 s / Pong coincidente / límite de 15 s] --> Retire[Retiro idempotente del socket]
    Close[Cierre del socket] --> Retire
    Retire -->|elimina canal y encola leave| Agent
    Offline[offline-world separado: ticks locales fijos] -->|la desconexión restaura| Visible
```

Cada conexión aceptada posee un token privado y un par público de ID y color.
El agente es dueño de todos los registros de jugador; los jugadores son registros
inmutables en lugar de agentes separados. `send` serializa las transiciones de
ingreso, entrada, tick y salida. El planificador envía acciones de tick a través
de esa misma cola del agente. Los callbacks concurrentes no pueden asignar
capacidad de forma independiente ni mutar un cuerpo.

El agente almacena `{:room ... :effects [...]}`. Un watch observa el sobre
confirmado y entrega sus efectos capturados. Una instantánea contiene tanto los
destinatarios como el mundo de ese tick; la publicación nunca vuelve a leer la
sala para reconstruirla. Una cola de un solo elemento reemplaza instantáneas
pendientes más antiguas fuera de la cola de física. La sobrecarga de ticks
descarta pulsos en lugar de acumular recuperaciones. Las tramas de entrada aún
encolan acciones individuales de sala; no existe un benchmark de inundación de
entradas.

Solo el servidor elige la identidad a partir de un token de conexión nuevo. Los
tokens confiables no son campos EDN. La membresía, las entradas y los cuerpos se
insertan o eliminan en la misma transición. Los ID monótonos son
independientes de los colores. Las cookies y pestañas no reanudan identidades
retiradas.

## Contratos de las funciones principales

| Función | Entrada → resultado | Efectos / propiedad |
| --- | --- | --- |
| `game/make-player` | color del cuerpo, X/Y de reaparición → jugador nuevo | Pura; tres vidas, punto de reaparición guardado, movimiento y combate bloqueados en estado neutro |
| `game/step` | mundo, entrada por ID de jugador existente, dt, tick de simulación opcional → siguiente mundo | Pura; avanza cuerpos activos y temporizadores inactivos, resuelve salidas antes de los golpes y reenvía el tick de simulación a la atribución de golpes |
| `game/step-player` | jugador, plataformas, intención, dt → siguiente jugador | Pura; orientación, enfriamiento, salto/bajada, gravedad, movimiento y contactos en su trayectoria |
| `game/collide-platforms-with-segments` | jugador, plataformas, dt, dirección opcional de Dash → `{:player :segments}` | Pura; resuelve hasta 4 contactos en su trayectoria y captura segmentos transitorios por tramos en `[0, 1]` |
| `game/collide-platforms` | jugador, plataformas, dt → jugador resuelto | Pura; devuelve `:player` a partir de `collide-platforms-with-segments` |
| `game/melee-target-ids` | jugadores, ID del atacante → conjunto de IDs objetivo | Pura; semicírculo frontal de centro a centro con radio 60 |
| `game/apply-melee-hits` | jugadores → jugadores resueltos | Pura; delega golpes cuerpo a cuerpo pendientes a `combat/resolve-hits` y actualiza los marcadores de golpes resueltos |
| `combat/select-offensive-action` | ¿bloqueado?, mapa de elegibles → keyword de acción o nil | Pura; elige a lo sumo una acción ofensiva por tick (`:nova > :grenade > :melee`) |
| `combat/pending-melee-events` | jugadores → vector de eventos | Pura; empaqueta los golpes cuerpo a cuerpo activos sin resolver como eventos de fuente única |
| `combat/hit-impulse` | especificación de impulso, porcentaje final → `{:dvx :dvy}` | Pura; evalúa la contribución de velocidad de un golpe según el porcentaje final del objetivo en el tick |
| `combat/radial-impulse-spec` | centro, objetivo, orientación del dueño, configuración → especificación de impulso | Pura; dirección radial con sesgo hacia arriba y atenuación, con respaldo `(0.8*facing-sign, -0.6)` cuando `d = 0` |
| `combat/radial-blast-event` | configuración de explosión, jugadores → mapa de evento | Pura; recopila objetivos dentro del radio (inclusive), excluyendo al dueño, sobre una misma instantánea compartida |
| `combat/resolve-hits` | jugadores, eventos, IDs resueltos opcionales y tick de simulación → `{:players :resolved-source-ids}` | Pura; resolución multifuente en dos pasadas sobre una misma instantánea, con consumo exactamente una vez, atribución de golpes y carga de Nova basada en daño |
| `projectile/make-grenade` | id, ID del dueño, jugador → mapa de granada | Pura; crea un proyectil de radio `6` en `(x + facing*22, y - 8)` sin vuelo en el tick de creación |
| `projectile/sweep-projectiles` | proyectiles, IDs de dueños activos, segmentos, plataformas, límites, dt → `{:projectiles :detonations}` | Pura; evalúa en su trayectoria la salida de límites, superficies, recorridos por tramos de oponentes y expiración para producir detonaciones |
| `projectile/step-projectiles` | proyectiles, IDs de dueños activos, límites, dt → proyectiles sobrevivientes | Pura; delega a `sweep-projectiles` sin plataformas ni oponentes |
| `projectile/remove-for-owner` | proyectiles, ID del dueño → proyectiles filtrados | Pura; elimina los proyectiles del ID de un jugador saliente sin detonación |
| `ledge/sweep-capture` | jugador, segmentos, plataformas, horizontal → `{:player :segments :captured?}` | Pura; evalúa en su trayectoria las esquinas superiores de `:main` a lo largo de los segmentos resueltos por colisión y ancla los agarres elegibles |
| `ledge/hanging?` / `ledge/clear-ledge-state` | jugador → booleano / jugador | Pura; inspecciona o limpia `:ledge-side` y `:ledge-hang-ticks-left` |
| `protocol/read-client-message` | trama de texto/binaria → entrada o error/respuesta | Decodificación EDN segura; contrato exacto de un solo valor, sin evaluación |
| `protocol/merge-pending-input` | entrada pendiente, nueva entrada → entrada combinada | Pura; dirección más reciente, OR de acciones puntuales |
| `protocol/snapshot-message?` | candidato → verdadero/falso | Pura; esquemas exactos, valores finitos e identidades válidas |
| `match/add-player` | mundo, ID, jugador de fábrica → mundo | Pura; propiedad en espera; reconciliación de cuenta regresiva |
| `match/remove-player` | mundo, ID → mundo | Pura; captura el abandono antes de la limpieza y la comprobación de resultado |
| `match/step` | mundo, entradas por jugador, dt → mundo | Pura; despacho de fases, `:simulation-tick`, atribución de caídas fuera de límites y carga de Nova, simulación de la lista de contendientes, resultados y reinicios |
| `match/result-for` | contendientes, tiempo restante → resultado o nil | Pura; prioridad del último contendiente y empates basados en puntuación |
| `match/ranked-standings` | contendientes → vector ordenado | Pura; vidas, porcentaje, abandonos e ID de visualización estable |
| `room/apply-room-message` | sala, mensaje confiable → sobre de sala/efectos | Pura; solo join/input/tick/leave; un paso de fase de 0.025 segundos por tick |
| `room/make-room` | callback de efectos → agente de la sala | Crea el agente y su watch; el callback recibe los efectos confirmados |
| `room/enqueue-room-message!` | agente, mensaje confiable → agente | Encola una transición serializada con `send` |
| `ticker/make-driver` | agente de la sala → controlador de pulso/parada | A lo sumo un tick pendiente; el planificador controla pulsos de 25 ms |
| `publication/publish!` | identificador del trabajador, efecto capturado → nil | Reemplaza la instantánea pendiente en una cola acotada |
| `server/broadcast-world!` | registro de canales, efecto capturado → nil | Codifica una vez y envía solo a los destinatarios capturados fuera de la cola de la sala |
| `heartbeat/make-driver` | callback de sonda, reloj monótono opcional → controlador | Rastrea desafíos coincidentes y el plazo límite; separado del tiempo de simulación |
| `server/start!` / `stop!` | host/puerto/public-dir → identificador; identificador → nil | Controla y limpia HTTP, ticker, latido, publicación y salidas encoladas |
| `transport/start!` / `stop!` | URL de página → sesión nueva; sin argumentos → cerrado | Deriva el endpoint, limpia búferes e ignora callbacks de sockets anteriores |
| `transport/send-input!` | intención exacta → sin resultado de juego | Envía de inmediato si está admitido; de lo contrario fusiona para la sesión actual |
| `client/advance-world!` | milisegundos transcurridos → residuo fraccional | Desconectado: avanza offline-world y luego copia al mundo; conectado: descarta tiempo y acciones |
| `client/frame` | canvas, tiempo/residuo previo, marca de tiempo RAF → siguiente RAF | Lee el mundo visible una vez para ambos renderizadores; no predice física de red |
| `client/init` / `stop!` | sin argumentos | Controla manejadores de eventos, RAF y transporte; un inicio repetido deja un solo bucle |

## Un tick completo de simulación

Primero se despacha la fase de partida: en espera no avanza el juego; la cuenta
regresiva inicia a los participantes limpios solo al expirar; al finalizar se
cuenta la pausa entre partidas y se reinicia a los miembros actuales. Para un tick en curso:

1. Avanza cada contendiente conectado y sin abandono una vez usando su intención
   propia o entrada neutra. Los registros en reaparición descuentan su temporizador
   y los registros eliminados permanecen quietos. Los observadores nunca entran en
   esta simulación. El bloqueo inicial ignora movimientos y acciones voluntarias
   hasta aterrizar con apoyo.
2. Decrementa la protección activa y los enfriamientos de habilidades y cuerpo a
   cuerpo, resuelve Q y E en cola o nuevos antes del movimiento, actualiza la
   orientación, selecciona a lo sumo una acción ofensiva elegible mediante
   `combat/select-offensive-action` (`:nova > :grenade > :melee`), terminando la
   protección de reaparición al aceptar un lanzamiento de granada, elige un paso de
   locomoción (bajar, saltar o Dash), aplica aceleración, fricción y gravedad, y
   luego evalúa superficies y esquinas en su trayectoria. El contacto superior con
   apoyo libera el bloqueo inicial y restaura un salto aéreo. Bajar ignora solo su
   plataforma almacenada.
3. Resuelve las salidas de círculo completo más allá de los límites de salida, consumiendo
   una vida antes del combate, excluyendo a los lanzadores que salieron de generar
   nuevas granadas y conservando segmentos transitorios de movimiento por tramos
   solo para cuerpos activos posteriores a las caídas fuera de límites. Evalúa en
   su trayectoria las granadas preexistentes con `projectile/sweep-projectiles`
   contra salidas estrictas de límites, superficies sólidas o semisólidas en
   descenso, segmentos de oponentes activos y expiración de tiempo de vida para
   producir proyectiles sobrevivientes y detonaciones; luego genera las granadas
   recién lanzadas de forma determinista con `:next-event-id` monótono. Congela
   los jugadores resultantes para cada secuencia cuerpo a cuerpo recién aceptada.
   Los objetivos inactivos e inmunes (con protección de reaparición o en Dash) se
   excluyen de los golpes de combate (aunque los cuerpos protegidos siguen
   activando granadas físicamente). Un fallo o un intento contra un objetivo inmune
   también consume su fuente/secuencia y su enfriamiento.
4. Construye los eventos de fuente pendientes mediante `combat/pending-melee-events`
   y `combat/radial-blast-event` y los resuelve juntos sobre esa instantánea
   compartida posterior al movimiento y a las caídas fuera de límites con
   `combat/resolve-hits`: suma primero los cambios elegibles de porcentaje, evalúa
   el impulso de cada golpe con el porcentaje final del objetivo (suprimiendo
   nuevos impulsos mientras Q esté activa), suma impulsos por eje, registra
   `:last-hit-by` / `:last-hit-tick` para el oponente que sumó más porcentaje en
   ese tick (desempate por el sufijo numérico más pequeño de `:player-N`), acumula
   la carga de Nova por daño cuerpo a cuerpo/granada infligido (`+0.5`, tope de
   `+20`/evento) y recibido (`+0.2`, tope de `+5`/tick), y registra juntos los
   marcadores de golpes cuerpo a cuerpo resueltos. La velocidad añadida mueve al
   objetivo en el siguiente tick.
5. Atribuye las caídas fuera de límites a partir de la lista común de contendientes previa a la
   pérdida (`<= 320` ticks y dueño sin abandono acredita `+1` a `:eliminations` más
   `+15` de carga de Nova; de lo contrario `+1` a `:self-falls`), captura las
   puntuaciones actuales de los contendientes y `:simulation-tick`, decrementa el
   reloj en curso y resuelve los resultados por último contendiente antes de la
   clasificación por límite de tiempo. Captura un resultado (conservando
   `:eliminations` y `:self-falls` en `:standings` sin cambiar el orden de
   clasificación) y limpia los proyectiles activos a `[]` al terminar la partida
   (las salidas de jugadores eliminan sus granadas propias por ID de jugador
   mediante `projectile/remove-for-owner`). Captura el resultado una sola vez.
6. Confirma el mundo, incrementa el tick de la sala y consume la entrada puntual
   conservando la dirección. Captura la instantánea para los miembros actuales y
   la publica tras la confirmación. Las transiciones de partida no añaden otro
   planificador ni reinician los IDs de conexión.

## Límite de modo en el navegador

Un socket OPEN con admisión aceptada suspende la física local, incluso mientras
espera su primera instantánea. Las instantáneas deben ser estrictamente más
recientes e incluir el ID asignado. Tanto el Canvas como el panel leen el mismo
mundo capturado por cuadro. No existe interpolación ni predicción.

El juego desconectado avanza un mundo de prueba local separado con intervalos de
cuadro acotados a 100 ms y ticks completos de 25 ms. En las transiciones de modo,
se descartan las acciones locales pendientes y el residuo transcurrido. La
desconexión restaura esa copia local, nunca un mundo de red. Las sesiones de sala
llena o expiradas conservan su aviso terminal en español; iniciar de nuevo es
explícito.

El cierre o la expiración retiran la propiedad de entrega una sola vez antes de
enviar la salida. El apagado detiene los planificadores y el trabajador propios,
cierra los canales HTTP y espera la limpieza de la sala. No detiene procesos no
relacionados. Las pruebas reales de socket en JVM y los dobles de Node cubren
límites distintos; [Verificación multijugador](multiplayer-verification.md)
contiene la lista de verificación en navegador nativo y dispositivos remotos.

## Ciclo de vida del jugador dentro del tick de la sala

`outside-arena?` consulta salidas estrictas de círculo completo contra los límites
del mundo. `resolve-ring-out` consume una vida una sola vez y limpia los efectos
físicos y de golpe. `active-player?` habilita el movimiento, los ataques y el
renderizado del cuerpo; el registro permanece bajo el mismo ID para la propiedad
de la conexión y la visualización en el panel.

Un registro que ya está en reaparición cuenta hacia atrás tres segundos de
simulación. Al expirar, `step-respawn` lo reconstruye mediante `make-player` en su
punto de reaparición guardado, conservando color, vidas y el ID externo. Ese tick
de retorno no realiza física adicional ni procesa acciones. `grant-spawn-protection`
otorga dos segundos completos; solo ticks activos posteriores decrementan la
protección antes de evaluar objetivos. Los registros eliminados nunca reaparecen.
La validación de instantáneas incluye límites finitos, puntos de reaparición
guardados, vidas enteras, ciclo de vida, coherencia entre fase y lista de contendientes,
temporizadores acotados y resultados capturados. Las admisiones comienzan en espera
con cero vidas; el inicio de partida y la reaparición otorgan protección. El
reinicio de partida reconstruye todas las conexiones actuales sin reemplazar sus
sesiones.

## Cachés de presentación

El panel de jugadores retiene nodos por ID exacto de jugador y contenedor actual.
Las instantáneas que solo contienen movimiento no reconstruyen filas ni reescriben
valores mostrados sin cambios. Los cambios de membresía reutilizan filas
sobrevivientes. La comparación de color usa el valor asignado en lugar de la
serialización CSS normalizada del navegador. El texto del reloj y el resumen de
partida cambian solo cuando cambia la cadena mostrada; la clasificación se reconstruye solo cuando cambia el resultado capturado o el contenedor. `stop!`
limpia las cachés de presentación. El Canvas sigue dibujando en cada RAF; ninguna
de estas cachés modifica el mundo inmutable ni determina el estado del juego.

La fila controlada usa un borde neutro y `aria-current`. El control sin conexión
corresponde a `player-1`; las conexiones admitidas usan su identidad asignada solo
después de la primera instantánea. Solo un contendiente activo visible recibe la
etiqueta neutra `Tú` en el Canvas. La etiqueta y el anillo de protección restauran
las propiedades del Canvas que modifican. El CSS escala la superficie base de
800 × 480 sin cambiar las coordenadas del mundo; las tarjetas ajustables y el
texto del endpoint mantienen visibles los controles de escritorio existentes.
