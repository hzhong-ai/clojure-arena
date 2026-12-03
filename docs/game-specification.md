# Especificación del juego

Clojure Arena es un juego de plataformas y pelea en el navegador para 2–4
jugadores conectados, con servidor autoritativo en Clojure/JVM (40 Hz,
0.025 s/tick), cliente ClojureScript en HTML5 Canvas y simulación pura
compartida (`.cljc`). Sin conexión corre un entorno local que controla a
`:player-1`.

## Escenario y plataformas

- Arena en Canvas lógico de 800 × 480 px (X a la derecha, Y hacia abajo).
- Plataforma sólida `:main` en `(170, 280)` (`460 × 16`); bloquea todas sus
  caras, y sus esquinas se tratan como redondeadas.
- Tres plataformas semisólidas (`120 × 8` cada una) en `:left` `(200, 210)`,
  `:right` `(480, 210)` y `:upper` `(340, 130)`; se atraviesan desde abajo o
  los lados y se aterriza desde arriba.
- Límites de salida: izquierda `-80`, derecha `880`, arriba `-160`, abajo
  `560`; la caída ocurre solo si todo el círculo sale estrictamente de un límite.

## Movimiento y controles

- Cuerpos circulares (16 px de radio) con velocidad horizontal hasta 220
  unidades/s (aceleración 880 unidades/s², fricción 1100 unidades/s²) y
  gravedad de 980 unidades/s².
- `A`/`D` fijan intención horizontal y orientación; pulsar ambas es neutral.
- `W` salta a `-420` unidades/s; cada jugador tiene 1 salto aéreo, recuperado
  al aterrizar sobre una plataforma. `S` baja por una semisólida sin gastarlo.
- Las acciones (`W`, `S`, clic principal, `Shift`, `Q`, `E`, `R`, `F`) actúan
  una vez por pulsación nueva (mantener la tecla no las repite); las rechazadas
  se descartan, salvo `Q`/`E`, que quedan en cola durante un Dash.
- Los cuerpos recién aparecidos o reaparecidos tienen el control bloqueado
  hasta su primer aterrizaje superior.

## Jugadores y sesiones

- Una sala compartida admite hasta 4 conexiones WebSocket (intenciones EDN
  validadas e instantáneas de estado del servidor; una sola conexión entra y
  espera); la
  quinta se rechaza con `:room-full`.
- Cada conexión recibe un ID monotónico `:player-N` y un color libre (`:cyan`,
  `:crimson`, `:amber`, `:green`); todos comparten física y habilidades.
- La desconexión o inactividad (Ping cada 5 s, límite de Pong de 15 s) elimina
  al miembro y libera su color; recargar o reconectar inicia una sesión nueva.

## Golpe y empuje

- El clic principal en la arena golpea en un semicírculo frontal de 60 px de
  radio (sin la vertical del atacante) con 0.25 s de espera; las plataformas no
  bloquean golpes.
- Sin puntos de vida: cada golpe suma `+10` puntos de porcentaje (sin tope).
- El empuje escala con el porcentaje posterior (`K = 200 + 3P` unidades/s en
  `(±0.8, -0.6)`), se suma aparte del tope voluntario de 220, siempre decae
  horizontalmente por fricción y se acumula por eje en golpes simultáneos.

## Vidas, protección y partidas

- Los contendientes inician con 3 vidas («oportunidades» en la
  interfaz), 0 % y 2 s de protección al aparecer
  (bloquea porcentaje e impulso, no caídas fuera de límites).
- Cada caída gasta 1 vida; si quedan vidas, reaparece a los 3 s con 0 %,
  enfriamientos reiniciados, bloqueo inicial y 2 s de protección. Con 0 vidas queda
  eliminado hasta la próxima partida.
- Una conexión espera; 2–4 inician una cuenta regresiva de 3 s (cancelada si
  bajan de 2) hacia una partida de 180 s (3 minutos).
- La partida termina si queda 1 contendiente sin abandonar con vidas (ganador),
  ninguno (empate) o expira el tiempo (más vidas, luego menor porcentaje; el
  empate en la cima es empate).
- Al terminar se limpian granadas activas, preparaciones de Nova y estado de
  borde; la partida queda congelada 5 s mostrando los resultados y luego todas
  las conexiones vuelven a la espera o a una nueva cuenta regresiva. Quien entra tarde
  observa con 0 vidas y sin cuerpo; quien sale abandona conservando sus cifras.

## Habilidades

Requieren un cuerpo activo y desbloqueado; los temporizadores avanzan solo con
la partida en curso, los enfriamientos se reinician al reaparecer y se ejecuta como máximo
una acción ofensiva (`F` > `R` > golpe) por tick.

- **Dash (`Shift`):** 400 unidades/s hacia donde mira durante 0.20 s (8 ticks),
  2.5 s de espera e inmunidad los 8 ticks; funciona en el aire (la gravedad
  sigue) y bloquea dirección y otras acciones salvo `Q`/`E`, que quedan en cola
  hasta que termina. Las paredes sólidas frenan el avance sin cortar inmunidad ni bloqueo.
- **Anti-empuje (`Q`):** 5 s activo, 10 s de espera; los golpes suman porcentaje,
  pero se suprimen nuevos impulsos. Puede quedar en cola durante un Dash.
- **Recuperación (`E`):** reduce el porcentaje un 30 % (`P * 0.70`), 12 s de
  espera; se rechaza en 0 %, no altera vidas ni velocidad y puede quedar en
  cola durante un Dash.
- **Granada de impulso (`R`):** 13 s de espera, 1 activa por dueño, termina la
  protección de reaparición. Lanza un proyectil de 6 px de radio (1.5 s máx.) que
  detona al chocar en su trayectoria con un rival, una plataforma sólida o una
  semisólida mientras desciende, o al expirar (100 px de radio, `+35 %`, impulso radial `K = 300 + 4P` con leve sesgo
  ascendente y atenuación lineal de 100 % en el centro a 60 % en el borde).
  Nunca golpea a su lanzador; si sale de los límites o pierde a su dueño (caída,
  salida o fin de partida) desaparece sin detonar.
- **Nova (`F`):** cuesta 100 de carga (persiste al reaparecer, se reinicia por
  partida) y termina la protección de reaparición. Prepara 0.25 s (10 ticks): siguen
  movimiento y gravedad, pero se bloquean las demás acciones y los agarres de
  borde; recibir golpes no la interrumpe, y caída, salida o fin de partida la
  cancelan sin devolver carga. Luego detona en torno al lanzador (125 px de
  radio, `+65 %`, impulso radial `K = 400 + 4P` con igual sesgo y
  atenuación lineal de 100 % a 60 %, sin golpear al lanzador). Carga por daño de
  golpe o granada infligido (`+0.5/%`, tope `+20`/evento), recibido (`+0.2/%`,
  tope `+5`/tick) y eliminaciones (`+15`).

## Recuperación en el borde

- Solo las esquinas superiores de `:main`, `(170, 280)` y `(630, 280)`, se
  agarran estando activo, desbloqueado, sin ascender (`vy >= 0`) y sin Dash,
  preparación de Nova ni bajada por semisólida.
- Pasar a 32 px o menos de la esquina durante el movimiento (manteniendo hacia
  `:main` o neutral) cuelga hasta 1 s (40 ticks) sin inmunidad ni recarga de salto aéreo; al colgar
  y al subir quedan deshabilitados golpes y habilidades.
- Pulsar `W` sube a `:main` en 0.20 s (0.10 s vertical, 0.10 s horizontal) si
  está despejado, restaurando el salto aéreo y el permiso de agarre.
- Pulsar `S`, mantener hacia afuera, expirar o recibir un golpe sin protección
  ni anti-empuje (`Q`) suelta a física normal; 1 agarre por cada aterrizaje sobre
  una plataforma.

## Atribución

- Cada cuerpo guarda al último rival cuyos golpes le sumaron porcentaje y el tick
  correspondiente (empates en el mismo tick se resuelven por mayor porcentaje sumado en ese tick
  y luego por menor `N` numérico en `:player-N`).
- Una caída dentro de los 8 s (320 ticks) siguientes acredita 1 eliminación (`+15` de carga de Nova)
  si ese atacante sigue como contendiente sin abandonar; si no, es autocaída.
- Eliminaciones y autocaídas aparecen en la clasificación sin alterar el orden.

## Interfaz

- Sigue el [sistema de diseño monocromo](design-system.md): superficies, bordes
  y avisos neutros; el color se usa solo en cuerpos y muestras de identidad.
- Marca al jugador controlado con `Tú` en el Canvas y en la lista de jugadores.
- El HUD muestra por jugador identidad y color, porcentaje, vidas, estado o
  protección, enfriamientos, carga de Nova, eliminaciones y autocaídas; el reloj
  y los resultados van en una sección de partida aparte.

## Alcance

- Fuera de alcance: bots, modos de entrenamiento, estadísticas por personaje,
  recursos gráficos personalizados y controles táctiles.
- También quedan fuera: predicción física en el cliente, interpolación de
  instantáneas y puntuación de victoria por eliminaciones.
