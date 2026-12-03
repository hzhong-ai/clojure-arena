# Combate local

## Aceptación de golpes

El Canvas pone en cola una intención `:attack?`. Antes del movimiento y antes
de que un aterrizaje pueda desbloquear la reaparición, `step-player` avanza el
enfriamiento del golpe cuerpo a cuerpo (limpiando `:melee-target-ids`) y ejecuta
un paso de selección ofensiva mediante `combat/select-offensive-action` (como
máximo una acción ofensiva elegible por tick con prioridad
`:nova > :grenade > :melee`, donde las solicitudes no elegibles de mayor
prioridad nunca bloquean a las de menor prioridad). `step-melee` delega en esos
mismos auxiliares de enfriamiento y aceptación. Cada jugador comienza con
`:melee-strike-id 0` y `:melee-cooldown-left 0`. Se decrementa el enfriamiento
en dt, se acota a cero dentro de `cooldown-epsilon` (1e-9), y se acepta una
solicitud nueva solo cuando el jugador está desbloqueado, no está en Dash y
tiene el enfriamiento listo. La aceptación incrementa la secuencia de ese
jugador y fija 0.25 segundos. A 25 ms por tick, el décimo tick posterior puede
aceptar otro golpe cuerpo a cuerpo. Los clics rechazados se consumen y nunca se
guardan hasta que esté listo. Los fallos también consumen el enfriamiento. La
aceptación dispara la consulta geométrica y la resolución unificada de golpes
descritas a continuación. Los impulsos agrupados se aplican después de la
selección de objetivos.

## Selección de objetivos tras el movimiento

`step` primero avanza a todos los jugadores y luego detecta los ID de golpe
recién incrementados. Cada nuevo golpe llama a `melee-target-ids` sobre el mismo
mapa final de jugadores. Su conjunto se guarda en `:melee-target-ids`; ese campo
se limpia en el siguiente paso aunque no se acepte ningún ataque nuevo. Ninguna
búsqueda en ticks posteriores extiende un fallo.

El alcance es un semidisco frontal de centro a centro con radio 60: la distancia
al cuadrado es como máximo 3600 y dx es estrictamente positivo hacia la derecha
o negativo hacia la izquierda. Se excluyen el ID del atacante y la línea
vertical central. El radio no amplía el alcance y las plataformas no lo
bloquean. Los objetivos múltiples y los atacantes simultáneos usan una misma
instantánea de estado, independientemente del orden de iteración del mapa de
jugadores.

## Porcentaje y presentación

`apply-melee-hits` delega los golpes sin resolver mediante
`combat/pending-melee-events` y `combat/resolve-hits`, sumando 10 puntos de
porcentaje por cada golpe elegible. Cada registro comienza con
`:accumulated-percentage 0`; los valores pueden superar 100 sin alterar el
movimiento normal ni representar HP. Los golpes sobre un mismo objetivo se
acumulan. El siguiente paso limpia los conjuntos de objetivos, de modo que el
ciclo ordinario no deja ninguna zona de golpe residual. Una protección explícita
contra repetición también resguarda al propio resolvedor.

`frame` e `init` desreferencian el mundo una sola vez y pasan ese mismo valor a
Canvas y a `render-players!`. El panel debajo de la arena lista el ID, la
muestra de color y el porcentaje, ordenados por ID. Solo la pequeña muestra
tiene color; las superficies y el texto son neutros. El renderizado lee el
estado sin actualizar la lógica de juego.

## Resolución única

Cada atacante comienza con `:melee-resolved-strike-id 0`. `apply-melee-hits`
selecciona únicamente secuencias mayores que ese marcador mediante
`combat/pending-melee-events`, las resuelve a través de `combat/resolve-hits` y
devuelve todos los efectos junto con los marcadores actualizados en un único
mapa inmutable. Incluso un conjunto de objetivos vacío o un objetivo
desaparecido consume el golpe. Volver a aplicar este resultado no puede sumar
porcentaje de nuevo. Distintos atacantes pueden resolver ambos la secuencia 1;
una secuencia aceptada posteriormente puede volver a golpear al mismo objetivo.

## Cálculo de impulso de prueba

`melee-knockback-impulse` es un calculador puro que devuelve `{:dvx ... :dvy ...}`
en unidades/s. Su configuración por defecto con nombre es
`{:base-impulse 200 :percentage-scale 3}`; un tercer argumento puede reemplazar
ambos valores. La magnitud es `K = 200 + 3P`, donde P incluye cada golpe
seleccionado sobre ese objetivo en el tick. La derecha aporta `(0.8K, -0.6K)` y
la izquierda aporta `(-0.8K, -0.6K)`. Se cuentan las direcciones antes de
escalar para que sus ejes combinados sean independientes del orden de los
golpes. No se promedia ni se acota a la velocidad voluntaria. Cero golpes
devuelven cero; los porcentajes por encima de 100 continúan escalando.

Un golpe hacia la derecha con P final = 10 produce (184, -138); dos golpes
opuestos con P final = 20 producen (0, -312). El calculador por sí solo no mueve
ningún cuerpo; `apply-melee-hits` aplica el cambio de velocidad devuelto después
de la selección de objetivos.

## Movimiento recibido y contactos

Para cada objetivo, primero se calcula el P final a partir de todos los golpes
pendientes y luego se calculan todas las contribuciones con ese mismo P. Su
impulso sumado se agrega tanto a `:vx`/`:vy` totales como a
`:knockback-vx`/`:knockback-vy` retenidos. Los marcadores de secuencia se
resuelven junto con esos efectos, de modo que una repetición no modifica ni el
porcentaje ni el movimiento. Los golpes no avanzan la posición una segunda vez;
el nuevo movimiento comienza en el tick siguiente.

Cada tick de movimiento resta la X recibida anterior de la X total para
recuperar la X voluntaria. Se aplica la aceleración de A/D o la fricción neutra
a la componente voluntaria y la misma fricción de 1100 unidades/s² de forma
independiente a la X recibida, y luego se recombinan. Solo el movimiento
voluntario apunta a 220; la velocidad total puede superarlo. La gravedad
actualiza la Y total mientras la Y retenida registra la componente recibida. Los
saltos válidos desde el suelo o en el aire reemplazan la Y total por -420 y
limpian la Y retenida antes de la gravedad, conservando la X recibida con su
decaimiento ordinario. Un salto rechazado no limpia ningún movimiento.

`resolve-contact` proyecta la velocidad total contra una normal entrante de
contacto y proyecta el vector retenido con la misma normal. Esto evita que el
movimiento recibido cancelado reaparezca en el siguiente tick y conserva la suma
de las componentes recibida y voluntaria en las esquinas redondeadas. Subir a
través de plataformas semisólidas sigue funcionando; un aterrizaje con soporte
en la cara superior limpia el movimiento vertical entrante recibido, desbloquea
la reaparición y restaura el salto en el aire. Nada de esto modifica la
orientación recordada.

## Frontera de integración local

Los cuatro registros de colores son datos locales de prueba. Solo `:player-1`
(cian) recibe entrada de A/D/W/S y clic desde el navegador. La misma escena
admite movimiento, saltos desde el suelo y en el aire, descenso a través de
plataformas, orientación, enfriamientos, selección de objetivos, acumulación y
empuje. El juego conectado usa la misma mecánica pura con entradas e
instantáneas de estado administradas por el servidor; los controles de prueba
anteriores describen únicamente el modo de respaldo sin conexión. Las vidas, la
reaparición y la protección frente a golpes entrantes siguen el ciclo de vida
descrito en [Simulación](simulation.md). [Partidas](matches.md) restringe el
combate conectado a los contendientes de una partida en curso. Los puntos de
salud (HP) y los oponentes automáticos están fuera de esta implementación.
Consulta la [arquitectura](architecture.md) para ver el tick completo y la
[guía de verificación](simulation-verification.md) para comprobaciones
reproducibles.

## Ciclo de vida y protección entrante

Solo los cuerpos activos pueden atacar o ser seleccionados. Las caídas fuera de
límites se resuelven después del movimiento y antes de la selección de
objetivos. Los objetivos activos protegidos quedan excluidos tanto por la
consulta como por el resolvedor; un golpe consumido no puede convertirse en un
golpe diferido cuando expire la protección. Los ataques salientes funcionan
normalmente después de que el aterrizaje los desbloquea. El temporizador de dos
segundos de protección se decrementa antes de la selección de objetivos de ese
tick y expira en el 80.º tick posterior de 25 ms. Bloquea el porcentaje y el
impulso en conjunto, pero no la gravedad, el movimiento, los contactos con
plataformas ni las caídas fuera de límites.

`immune-player?` combina la protección de reaparición con un Dash activo. La
inmunidad nominal de 180 ms del Dash se cuantiza al primer límite de 25 ms igual
o posterior: el tick de activación es el tick 1 del Dash, los golpes evaluados
en los ticks 1–8 se consumen sin efecto, y la evaluación de golpes del tick 9 ve
un objetivo normal. Al igual que la protección, un golpe rechazado por el Dash
nunca se convierte en un golpe diferido.

## Anti-empuje (Q)

Una pulsación nueva de Q (`:antiknockback? true`) fija
`:antiknockback-seconds-left 5` y `:antiknockback-cooldown-left 10` para un
cuerpo activo y desbloqueado cuyo enfriamiento esté en cero. Se resuelve antes
de la locomoción, por lo que puede iniciarse en el mismo tick que un Dash o un
golpe cuerpo a cuerpo; nunca termina la protección de reaparición. Ambos
temporizadores se decrementan al inicio de cada tick activo posterior: Q cubre
el tick de activación más 199 ticks posteriores, expira antes de la evaluación
de golpes del 200.º tick y puede volver a usarse 400 ticks después de la
activación. Las solicitudes mientras Q está activa no se acumulan ni reinician
su duración.

Una pulsación de Q durante un Dash ya activo fija
`:antiknockback-buffered? true`. En el primer tick posterior al Dash se activa
antes del movimiento y del daño si el enfriamiento está listo, y en caso
contrario se descarta, de modo que los golpes del tick 9 ya encuentran a Q
activa.

Mientras Q está activa, `apply-melee-hits` sigue sumando el porcentaje del golpe
y consumiendo el ataque, pero no añade impulso a la velocidad total ni a la
recibida. El movimiento recibido previamente, la gravedad, los contactos y las
caídas fuera de límites continúan con normalidad. Los objetivos inmunes se
excluyen antes de considerar Q, por lo que la inmunidad de reaparición o de Dash
también bloquea el porcentaje. Una caída fuera de límites limpia tanto la Q
activa como la Q en cola; el cuerpo reaparecido tiene el enfriamiento listo.
Canvas dibuja un anillo neutro discontinuo y la fila del panel muestra «Q activa
N s», «Q tras el Dash», «Q en N s» o «Q lista».

## Recuperación de porcentaje (E)

Una pulsación nueva de E (`:recover? true`) establece `P = max(0, P * 0.7)` y
`:recover-cooldown-left 12` para un cuerpo activo y desbloqueado con el
enfriamiento listo y un porcentaje positivo; en cero exacto se rechaza sin
consumir el enfriamiento. Es una reducción relativa (80 → 56, 20 → 14), aplicada
antes de la locomoción y antes de los golpes de ese tick, de modo que un golpe
simultáneo suma su +10 al valor recuperado y calcula su impulso a partir de ese
porcentaje final. Los impulsos anteriores nunca se reescriben: E no cambia
vidas, velocidad, movimiento recibido, salto en el aire, protección ni ningún
otro enfriamiento. Puede activarse en el mismo tick que Q, un Dash o un golpe
cuerpo a cuerpo, vuelve a estar lista 480 ticks después de la activación y se
restablece con el cuerpo reaparecido.

Una pulsación de E durante un Dash ya activo fija `:recover-buffered? true` y se
reintenta en el primer tick posterior al Dash, igual que Q; una E en cola que
encuentre porcentaje cero o un enfriamiento en curso se descarta. Una caída
fuera de límites limpia el estado en cola.

La simulación, las instantáneas de estado y `match/result-for` conservan
precisión completa de punto flotante, por lo que 56 sigue venciendo a 56.04 al
cumplirse el límite de tiempo y solo un empate exacto en el valor almacenado
produce empate. `format-percentage` muestra como máximo un decimal y omite un
`.0` final en las filas del panel y en la clasificación («56 %», «17.5 %»). La
fila del panel muestra «E lista», «E tras el Dash» o «E en N s».

## Resolución unificada de múltiples fuentes (`combat.cljc`)

`combat.cljc` se encarga de la resolución pura de golpes tras el movimiento y
las caídas fuera de límites entre fuentes de golpe heterogéneas sobre una misma
instantánea de estado compartida de jugadores:

- **Selección ofensiva única:** `combat/select-offensive-action` elige como
  máximo una acción ofensiva elegible por tick en orden
  `:nova > :grenade > :melee` (devolviendo `nil` cuando el jugador está
  bloqueado o en Dash). Las acciones de mayor prioridad no implementadas o no
  listas no bloquean a las elegibles de menor prioridad.
- **Eventos con fuente única:** `combat/pending-melee-events` empaqueta los
  golpes cuerpo a cuerpo activos (`:melee-strike-id > :melee-resolved-strike-id`)
  como eventos identificados por `:source-id` (`[:melee attacker-id strike-id]`).
- **Resolución de objetivos en dos pasadas:** `combat/resolve-hits` filtra los
  `:source-id` ya resueltos, ordena los eventos y los objetivos por evento de
  forma determinista según el ID impreso para que el orden del mapa de jugadores
  no tenga efecto, elimina oponentes duplicados por evento fuente y excluye
  autogolpes, objetivos inactivos y objetivos inmunes (`combat/immune-target?`).
  Para cada objetivo afectado, la pasada 1 suma el porcentaje de cada golpe
  elegible sobre `:accumulated-percentage`, y la pasada 2 evalúa cada golpe
  mediante `combat/hit-impulse` con ese porcentaje final del tick y suma los
  impulsos por eje en `:vx`, `:vy`, `:knockback-vx` y `:knockback-vy`.
- **Precedencia y consumo único:** `immunity > Q` rige para todas las fuentes de
  golpe (`combat/immune-target?` bloquea tanto el porcentaje como el impulso;
  `combat/antiknockback-active?` aplica la suma combinada de porcentaje mientras
  suprime todo impulso nuevo). Cada `:source-id` nuevo (incluidos los fallos,
  objetivos ausentes, autogolpes, objetivos inactivos y objetivos inmunes) se
  agrega a `:resolved-source-ids` para que repetir el lote no tenga efecto.
  `game/apply-melee-hits` delega en `combat/pending-melee-events` y
  `combat/resolve-hits`, y luego registra `:melee-resolved-strike-id` en cada
  atacante cuerpo a cuerpo resuelto.

## Granada de impulso (R)

Una pulsación nueva de R (`:grenade? true`) usa la prioridad `R > melee` en
`combat/select-offensive-action` y se acepta para un cuerpo activo, desbloqueado
y que no esté en Dash, con `:grenade-cooldown-left` en cero y sin ninguna
granada activa perteneciente a ese ID de jugador. La aceptación inicia de
inmediato el enfriamiento completo de `13` s (`520` ticks, sin decrementarlo en
el tick de lanzamiento) y termina cualquier protección de reaparición activa
antes de que se ejecute la selección de objetivos cuerpo a cuerpo del mismo
tick; las solicitudes rechazadas no consumen enfriamiento y conservan la
protección de reaparición.

Si el lanzador permanece activo tras la resolución de caídas fuera de límites,
`projectile/make-grenade` asigna el siguiente `:next-event-id` monótono
(ordenado de forma determinista por ID de propietario) y crea un proyectil de
radio `6` en `(x + facing*22, y - 8)` con velocidad `(facing*320, -260)`
unidades/s, gravedad de `600` unidades/s² y un tiempo de vida de `1.5` s (`60`
ticks de vuelo). Una granada recién creada ni se mueve ni envejece en su tick de
creación.

En ticks posteriores de partida en curso, `projectile/sweep-projectiles` evalúa
la trayectoria de las granadas preexistentes en `[0, dt]` frente a la salida
estricta de los límites de salida con radio `6`, superficies sólidas, caras
superiores y extremos superiores de plataformas semisólidas en descenso, los
segmentos transitorios de movimiento por tramos de los oponentes activos tras
resolver las caídas fuera de límites (`collide-platforms-with-segments`), y el
vencimiento del tiempo de vida. Una salida de los límites de salida anterior o
en empate exacto, la pérdida de una vida del propietario, la salida del
propietario (`projectile/remove-for-owner`, indexada por ID de jugador y no por
color reutilizado) y la finalización de la partida eliminan la granada sin
detonarla. En caso contrario, la granada detona una sola vez en su primer
contacto en su trayectoria o al vencer su tiempo de vida, rompiendo los empates
exactos de tiempo de forma determinista por clave de
plataforma/oponente/vencimiento e ID de evento estable. El paso ascendente y los
costados o caras inferiores de las plataformas semisólidas siguen siendo
atravesables; no hay rebote, perforación, retención de mecha ni reacción en
cadena entre granadas.

Los oponentes protegidos (con protección de reaparición o en Dash) igualmente activan físicamente la detonación al hacer contacto sin recibir efectos de
golpe, mientras que los propietarios nunca activan ni reciben daño de su propia
granada. Cada detonación llama a `combat/radial-blast-event` sobre la
instantánea de estado posterior al movimiento con un radio inclusivo de `100` px
de centro a centro (sin oclusión por plataformas), sumando `+35` puntos de
porcentaje y un impulso radial con sesgo ascendente
`normalize(dx, dy - 0.35*d) * (300 + 4P) * (1 - 0.4 * d / 100)`, con respaldo de
`K` completo `(0.8*facing-sign, -0.6)` cuando `d = 0`. Los eventos simultáneos
de golpe cuerpo a cuerpo y granada se resuelven juntos en una sola llamada a
`combat/resolve-hits`, compartiendo el porcentaje final del tick del objetivo
con independencia del orden de iteración. Canvas dibuja cada granada activa como
un círculo neutro de radio `6` (relleno `#f2f2f2`, trazo `#9c9c9c`) y la fila
persistente del HUD muestra «R lista» o «R en N s».

## Carga de Nova

Cada jugador en el ámbito de la partida comienza con `:nova-charge 0`
(`[0, 100]`, validado en `protocol/snapshot-message?` y exigido en `0` durante
`:waiting`). No existe ganancia pasiva con el paso del tiempo:

- **Daño infligido (`combat/resolve-hits`):** `+0.5` de carga por punto de
  porcentaje efectivamente infligido con golpe cuerpo a cuerpo o granada
  (`#{:melee :grenade}`), con un tope de `+20` por cada evento único `:source-id`
  (`+5` por objetivo de golpe cuerpo a cuerpo, `+17.5` por una granada de un
  solo objetivo, `+20` por granadas de múltiples objetivos).
- **Daño recibido (`combat/resolve-hits`):** `+0.2` de carga por punto de
  porcentaje efectivamente recibido de golpe cuerpo a cuerpo o granada, con un
  tope de `+5` por tick por víctima.
- **Crédito por eliminación (`match/step`):** `+15` de carga por eliminación
  acreditada por caída fuera de límites, incluidos los créditos otorgados a
  contendientes que ya estén reapareciendo, siempre acotado a `[0, 100]`.
- **Interacciones que no aportan carga:** los golpes bloqueados por `Q` siguen
  sumando porcentaje y, por lo tanto, otorgan carga tanto por daño infligido
  como por daño recibido. La recuperación con `E`, los fallos contra inmunidad
  (protección de reaparición o Dash activo), el daño de la explosión de Nova,
  las autocaídas, los abandonos, los ticks en espera/cuenta regresiva/finalizada
  y el paso del tiempo otorgan cero carga.

`:nova-charge` pertenece a la sesión de partida y no al cuerpo físico:
`step-respawn` la conserva ante la pérdida de vidas, mientras que los inicios de
partida nuevos, los reinicios de nueva partida y las conexiones nuevas (incluso
reutilizando un color liberado) comienzan en `0`. Cada fila persistente de
jugador muestra `client/nova-charge-label` («Nova N/100») y una barra neutra
`.nova-bar` (`#101010` / `#484848` / `#f2f2f2`), actualizando los nodos del DOM
solo cuando cambian los valores mostrados.

## Explosión de Nova (F)

Una pulsación nueva de F (`:nova? true`) tiene la máxima prioridad ofensiva
(`:nova > :grenade > :melee`) en `combat/select-offensive-action` y solo se
acepta para un cuerpo activo, desbloqueado, que no esté en Dash ni ya en
preparación, y con `:nova-charge` exacto de `100` (nunca en cola). La aceptación
consume `100` de inmediato (`:nova-charge 0`, sin enfriamiento separado), fija
`:nova-windup-ticks-left 10` y termina cualquier protección de reaparición
activa antes de la selección de objetivos del mismo tick; las solicitudes
rechazadas conservan la carga y la protección de reaparición y permiten ejecutar
`R` o un golpe cuerpo a cuerpo de menor prioridad.

Durante la preparación de `0.25` s (`10` ticks posteriores), continúan el
movimiento horizontal normal, la gravedad, el movimiento recibido y los
contactos con plataformas, mientras se descartan saltos, descensos a través de
plataformas, golpes cuerpo a cuerpo, Dash y nuevas habilidades (Q, E, R, F). Los
golpes entrantes suman porcentaje e impulso con normalidad sin cancelar la
preparación. Una caída fuera de límites (incluso en el propio 10.º tick), la
salida del jugador o la finalización de la partida cancelan
`:nova-windup-ticks-left` a `0` sin detonación ni reembolso de carga;
`protocol/snapshot-message?` exige cero preparaciones activas fuera de
`:running`.

En el 10.º tick posterior, tras el movimiento y las caídas fuera de límites, un
propietario activo sobreviviente detona una sola vez desde su centro posterior
al movimiento mediante `combat/radial-blast-event`: radio inclusivo de `125` px
de centro a centro (sin comprobación de línea de visión y excluyendo al
propietario), `+65` puntos de porcentaje e impulso radial con sesgo ascendente
`normalize(dx, dy - 0.35*d) * (400 + 4P) * (1 - 0.4 * d / 125)` con respaldo de
`K` completo `(0.8*facing-sign, -0.6)` cuando `d = 0`. La inmunidad
(`spawn`/`dash`) y `Q` siguen las reglas compartidas de `combat/resolve-hits`, y
el daño de la explosión de Nova no otorga carga basada en daño a ninguna de las partes (las eliminaciones acreditadas posteriormente siguen otorgando
`+15`). Canvas dibuja un contorno neutro en expansión hacia `125` px durante la
preparación, las filas persistentes muestran el estado activo de preparación y
`#controls` incluye F.
