# Simulación

La simulación compartida está en `src/clojure_arena/game.cljc`. Sus funciones reciben valores y devuelven un nuevo mundo; los efectos de teclado, reloj, DOM y Canvas pertenecen a `client.cljs`.

## Mundo y movimiento

`initial-world` contiene una plataforma sólida, tres plataformas semisólidas visibles y cuatro jugadores locales de prueba indexados por ID.
Los jugadores en descenso aterrizan sobre la parte superior de las semisólidas y sobre los arcos de sus extremos superiores; el movimiento ascendente, lateral e inferior las atraviesa.
La entrada de la plataforma principal y el primer jugador son:

```clojure
{:platforms [{:id :main :type :solid :x 170 :y 280
              :width 460 :height 16 :color "#9c9c9c"}]
 :players {:player-1 {:x 400 :y 160 :vx 0 :vy 0
                      :knockback-vx 0 :knockback-vy 0 :radius 16
                      :spawn-locked? true :air-jumps-left 1
                      :drop-through-platform-id nil
                      :color "#22d3ee" :facing :right
                      :melee-cooldown-left 0 :melee-strike-id 0
                      :melee-resolved-strike-id 0 :melee-target-ids #{}
                      :accumulated-percentage 0}}}
```

El fondo es `#101010`; la plataforma es gris neutro y solo los cuerpos de los jugadores y sus muestras de identidad tienen color. La gravedad es de `980` unidades/s² hacia abajo. La intención horizontal apunta a ±220 unidades/s con hasta 880 unidades/s². La entrada neutra aplica `horizontal-friction` a 1100 unidades/s² hacia cero, sin invertir la velocidad. En el tick de 25 ms del cliente, esos cambios son como máximo de 22 y 27.5 unidades/s respectivamente. Un bloqueo inicial fuerza la intención horizontal a cero mientras la gravedad y las colisiones continúan. Desde el reposo, diez ticks manteniendo una dirección alcanzan 220; desde 220, el frenado neutro se detiene en ocho ticks y recorre otras 19.25 unidades en espacio libre.

`step` recibe un mundo, un mapa de entradas por jugador y `dt` en segundos. Por ejemplo, `{:player-1 {:horizontal 1 :jump? true}}` controla solo ese ID. Reduce sobre los jugadores existentes y llama a `step-player` una vez por registro con las mismas plataformas y dt. Una entrada ausente o nil es neutra; los ID desconocidos nunca crean jugadores.

`step-player` recibe un jugador, las plataformas, `{:horizontal ... :jump? ... :drop? ...}` y dt. Una dirección ausente toma cero por defecto; las banderas de acción ausentes toman falso por defecto. Su orden es:

1. Limpiar una excepción para bajar a través finalizada u obsoleta y neutralizar la intención horizontal mientras dure el bloqueo inicial. Una intención aceptada negativa o positiva recuerda la orientación izquierda o derecha; la neutra la conserva.
2. Buscar el soporte actual. Una solicitud S sin bloqueo inicial sobre una semisólida registra su ID en `:drop-through-platform-id`; esto tiene prioridad sobre una W simultánea. En caso contrario, llamar a `apply-jump` antes de la gravedad. Los saltos desde el suelo conservan la cuota de salto aéreo; los saltos en el aire gastan una. Las solicitudes bloqueadas o sin cuota disponible se descartan.
3. Separar la componente X total en la parte voluntaria y la recibida. Acelerar o frenar la parte voluntaria, amortiguar la X recibida de forma independiente y recombinarlas. Sumar `980 × dt` a la velocidad vertical total. Los saltos válidos limpian la Y recibida.
4. Llamar a `collide-platforms` y volver a limpiar la excepción usando la posición resultante.

Desde un centro apoyado en Y = 264, el primer tick de despegue termina en Y = 254.1125 con vy = −395.5. Mantener W no cambia la altura del salto. Cada pulsación nueva de W cuenta como una solicitud. Tanto un salto desde el suelo como el único salto aéreo permitido reemplazan la velocidad vertical por -420 antes de sumar la gravedad.

## Soporte, aparición y cuota de salto

`grounded?` es verdadero cuando la velocidad vertical es cero, el centro del círculo queda dentro del rango horizontal de la plataforma y sus pies coinciden con la parte superior dentro de `contact-epsilon`. `supporting-platform` recibe el vector de plataformas y devuelve la entrada de soporte, o `nil` en caso contrario. Excluye la excepción activa para bajar a través y desempata soportes coincidentes mediante ID estable.

El jugador inicial cae con los controles bloqueados. Un aterrizaje sobre una plataforma resuelto establece `:spawn-locked?` en falso y restaura `:air-jumps-left` a uno. Los contactos laterales, inferiores y de esquina no hacen ni lo uno ni lo otro. Un salto desde el suelo conserva la cuota; caminar más allá de un extremo también la conserva. Un salto aéreo aceptado la reduce a cero, y un aterrizaje sobre una plataforma posterior la restaura. `apply-jump` comprueba el soporte al inicio del tick, por lo que una acción rechazada durante el tick de aterrizaje no queda en cola para después de aterrizar.

## Contacto e integración

`move-player` avanza el centro del círculo usando velocidad y segundos. `supported-travel-time` acota el desplazamiento a lo largo de una parte superior con soporte y deja que la gravedad comience después de salir de un extremo. `earliest-contact` elige el contacto más temprano entre las superficies de plataforma elegibles y usa el orden estable de ID para empates exactos de tiempo. `platform-contact` comprueba solapamientos y contactos en su trayectoria contra las caras y esquinas redondeadas de cada rectángulo; `resolve-contact` elimina la velocidad normal total hacia adentro y proyecta el vector recibido retenido con la misma normal de contacto. `collide-platforms-with-segments` permite hasta cuatro contactos por tick, usa una tolerancia de `1e-9` y devuelve `{:player ... :segments [...]}` donde `:segments` contiene los segmentos transitorios de movimiento por tramos en `[0, 1]` resueltos tras colisiones (nunca persistidos en las instantáneas de estado del mundo) para que las granadas comprueben su trayectoria contra los recorridos realmente desviados; `collide-platforms` devuelve solo el jugador resuelto.

El mundo contiene la plataforma sólida principal más tres semisólidas con contorno neutro; las colecciones de sólidas construidas comparten el mismo presupuesto de cuatro contactos. Cualquier parte superior plana sólida o semisólida permite saltar. Véase [Arquitectura](architecture.md) para la distribución de responsabilidades y [Verificación de la simulación](simulation-verification.md) para las comprobaciones.

## Presentación de plataformas

Los contornos izquierdo y derecho están en (200, 210) y (480, 210), cada uno de 120 × 8. El contorno superior está en (340, 130), también de 120 × 8. `draw-platform` usa `fillRect` para sólidas y `strokeRect` para semisólidas; el tipo se comunica mediante el tratamiento de la forma con colores neutros.

## Contactos en plataformas semisólidas

`semisolid-contact` acepta únicamente trayectorias descendentes sobre la parte superior o las esquinas superiores. `semisolid-corner-overlap` corrige la penetración en los extremos superiores al moverse alrededor de un extremo. No existen paredes laterales ni contactos inferiores en las semisólidas. El soporte requiere que el centro del círculo esté dentro del tramo plano; el contacto solo de esquina mantiene el bloqueo inicial y el salto aéreo gastado. El desplazamiento con soporte termina en el extremo del centro, y el tiempo restante de caída sigue el contorno redondeado.

## Bajar a través y ciclo de vida de la entrada

S captura una solicitud `:drop?` independiente con el mismo ciclo de vida de pulsación nueva que W. `read-inputs` conserva ambas banderas; `consume-inputs!` limpia ambos pulsos de acción y conserva A/D mantenidas. Perder el foco, detener y reiniciar limpian toda la entrada. Mantener S no vuelve a bajar a través tras aterrizar en otra plataforma; se requiere una pulsación nueva.

Bajar a través solo es elegible sin bloqueo inicial y con soporte en la parte superior plana de una semisólida. Las solicitudes en sólida, en el aire, con bloqueo inicial o solo en esquina no crean una excepción. Una bajada aceptada aplica la gravedad ordinaria sin teletransporte ni impulso adicional; el primer tick neutro de 25 ms desciende el centro en 0.6125 y suma vy = 24.5. Conserva el salto aéreo. Las demás plataformas mantienen sus reglas normales de colisión.

`drop-through-platform?` comprueba el ID almacenado del jugador frente a cada semisólida. `clear-drop-through` limpia ese ID cuando todo el círculo queda debajo de la base (`y - radius >= platform-y + height`), cuando los pies vuelven por encima de la parte superior con la tolerancia de 1e-9, o cuando la plataforma desaparece o deja de ser semisólida. La limpieza se ejecuta antes y después del movimiento. Un salto aéreo durante un cruce parcial puede volver a elevarse por encima de la parte superior, limpiar la excepción y aterrizar de nuevo sobre la misma plataforma.

## Registros de jugador

`make-player(color, x, y)` crea un registro inmutable plano con velocidad cero, radio 16, controles con bloqueo inicial, un salto aéreo, sin excepción para bajar a través y orientación a la derecha. `local-player-fixtures` aporta cian en (400, 160), carmesí en (260, 160), ámbar en (540, 160) y verde en (350, 160). Los ID son claves del mapa, independientes del color. `draw-world` dibuja cada valor de `:players` sin modificarlo. `step` hace avanzar los cuatro registros de forma independiente. El navegador envuelve cada entrada consumida en `{local-player-id inputs}`, donde `local-player-id` es `:player-1`. Los otros tres registros reciben entrada neutra y siguen cayendo, aterrizando y frenando. La locomoción no lee ningún otro registro de jugador, por lo que el orden de iteración del mapa no puede cambiar el resultado. Los bloqueos, los saltos aéreos y las excepciones para bajar a través permanecen locales a cada registro.

## Orientación recordada

Cada registro posee `:facing`, inicialmente `:right`. En `step-player`, el bloqueo inicial neutraliza la entrada horizontal antes de que una intención negativa o positiva registre `:left` o `:right`. Esto ocurre antes de la aceleración: solicitar izquierda mientras vx sigue siendo positiva orienta de inmediato a la izquierda. La entrada neutra, mantener ambas teclas, perder el foco, la fricción, la gravedad, los saltos, bajar a través, el contacto y los cambios solo de velocidad conservan la orientación anterior. Una dirección rechazada durante el primer tick de aterrizaje surte efecto únicamente si sigue mantenida en el tick siguiente.

`draw-player` dibuja un punto neutro `#f2f2f2` de radio 3 a medio radio del cuerpo a la izquierda o a la derecha de su centro. Lee la orientación en lugar de inferirla a partir de vx. Solo los cuerpos de los jugadores y sus muestras de identidad usan tono de color.

## Intención del puntero principal

Únicamente el Canvas de la arena escucha `pointerdown` con botón 0. Una pulsación almacena `:attack?` en `pending-attack`; las lecturas lo conservan y el siguiente tick fijo lo consume junto con W/S. Múltiples pulsaciones antes de un tick se fusionan. Mantener el puntero no repite la acción. Perder el foco, detener y reiniciar descartan los ataques pendientes; reemplazar el Canvas elimina su manejador de eventos anterior. El siguiente tick puede aceptarlo mediante `step-melee`; la selección de objetivos, el porcentaje y los impulsos recibidos siguen siendo decisiones de la simulación.

Después de que cada jugador termina su movimiento, `step` selecciona objetivos para los nuevos golpes aceptados a partir de ese resultado compartido y llama a `apply-melee-hits` una vez. El porcentaje y los impulsos sumados usan el porcentaje final del objetivo. Véase [Combate local](combat.md) para enfriamientos, resolución exactamente una vez y movimiento retenido.

## Límites de salida

El mundo almacena `:blast-bounds {:left -80 :right 880 :top -160 :bottom 560}`. `outside-arena?` es una consulta pura de círculo completo: el toque exacto o el cruce parcial no constituyen una salida. El círculo debe quedar estrictamente más allá de algún límite. El canvas visible de 800 × 480 no es el límite de pérdida. Los límites son datos validados del mundo en las instantáneas de estado, independientes de la geometría de las plataformas; la consulta en sí nunca modifica jugadores ni consume oportunidades.

## Oportunidades del jugador

`make-player` inicializa `:stocks 3` y `:lifecycle :active`. Las vidas son las oportunidades restantes, independientes del porcentaje y del movimiento. Las instantáneas de estado admiten cuerpos activos o reapareciendo con 1–3 vidas enteras y registros eliminados con 0. La admisión a una partida agrega registros en espera con cero vidas y sin temporizadores. Solo los jugadores de la lista de contendientes en curso entran en la simulación conectada; la transición por pérdida de vida que sigue controla la participación dentro de ella.

## Una vida por salida

El tick mueve los cuerpos activos y luego `resolve-ring-out` comprueba cada resultado antes de la selección de objetivos cuerpo a cuerpo. Una salida descuenta una sola vez, congela el movimiento, limpia la bajada, el enfriamiento y los efectos de golpe pendientes, y pasa a estado de reaparición o eliminación. El porcentaje permanece visible hasta que una vida nueva lo reemplaza. Los registros inactivos no se mueven, no golpean ni reciben golpes. El dibujado omite sus cuerpos; se conservan la identidad de conexión y la titularidad de la entrada. Los ticks de sala consumen con normalidad los pulsos de acción inactivos y conservan solo la última dirección. Los cuerpos supervivientes regresan mediante la fábrica con punto de reaparición guardado al vencer el tiempo de espera.

## Panel de oportunidades

El Canvas dibuja solo los cuerpos activos. El panel conserva cada identidad conectada con su muestra de color, porcentaje, oportunidades restantes y etiqueta de ciclo de vida en español. Los jugadores inactivos siguen recibiendo instantáneas de estado bajo su ID asignado; perder vidas no los desconecta. El renderizado es de solo lectura y elimina una fila únicamente cuando su jugador abandona el mundo.

## Espera de reaparición

Una caída fuera de límites con vidas restantes instala un `:respawn-seconds-left 3` completo; ese tick de pérdida no lo reduce. Solo los ticks inactivos posteriores restan dt. El épsilon compartido ajusta los residuos diminutos a cero y alcanza la disponibilidad en el 120.º tick posterior de 25 ms. Los jugadores eliminados no tienen temporizador. Las instantáneas de estado validan valores finitos de 0 a 3; el panel redondea hacia arriba los segundos propiedad de la simulación y nunca mide tiempo de reloj real. Al vencer, se reconstruye un cuerpo nuevo sin volver a moverlo en el tick de regreso.

## Regreso con cuerpo nuevo

La fábrica almacena `:spawn-x/:spawn-y`. Al vencer el tiempo de espera, `step-respawn` reconstruye mediante esa fábrica y conserva únicamente el ID externo del jugador, el color y las vidas restantes. Se reinician el porcentaje, el movimiento total y recibido, la orientación, los saltos, la excepción para bajar a través, el enfriamiento, las secuencias y los objetivos. Los controles permanecen bloqueados hasta un aterrizaje sobre una plataforma. La rama de regreso ignora las acciones y no ejecuta física; los ticks posteriores reanudan la caída ordinaria. Los pulsos de acción inactivos son consumidos por los relojes de entrada de la sala y locales, de modo que ningún salto o ataque previo puede reproducirse tras aterrizar.

## Protección contra golpes entrantes

Las nuevas admisiones ordinarias comienzan sin protección. `grant-spawn-protection` devuelve un nuevo jugador activo con `:protection-seconds-left 2`; los valores inactivos no cambian. La reaparición otorga la duración completa en el tick de regreso. Solo los ticks activos posteriores la consumen, antes del movimiento, la caída fuera de límites y la selección de objetivos cuerpo a cuerpo. Al llegar a cero, los golpes de ese tick ya pueden aplicarse. Un golpe rechazado por protección igualmente se consume; la protección no pospone impactos ni impide caídas fuera de límites. El inicio de la partida también otorga dos segundos completos a cada participante recién reconstruido sin consumirlos en su tick de inicio.

El Canvas añade un anillo blanco neutro alrededor de un cuerpo protegido y el panel añade «Protegido N s» con tiempo de simulación redondeado hacia arriba. Ambos desaparecen al llegar a cero. Los colores de los cuerpos siguen reservados para la identidad; las vidas, el ciclo de vida y la protección son campos separados. Con cero vidas el jugador permanece conectado y eliminado; la capa de partida registra la victoria o los resultados por límite de tiempo y más adelante reconstruye las conexiones actuales para una revancha. El modo sin conexión conserva su mundo más simple sin partidas.

## Dash

Una pulsación nueva de Shift (`:dash? true`) inicia un Dash para un cuerpo activo y sin bloqueo inicial cuyo `:dash-cooldown-left` sea cero. Cada tick resuelve como máximo una acción de locomoción en el orden bajar a través con S con soporte, salto elegible con W y luego Dash; una bajada no elegible (en el aire o sobre una plataforma sólida) o un salto no elegible (sin salto aéreo restante) no lo bloquean. La activación fija la orientación y establece `:dash-ticks-left 8` y `:dash-cooldown-left 2.5`.

`step-player` decrementa ambos valores al inicio de cada tick activo posterior, antes de leer solicitudes, por lo que el tick de activación nunca consume enfriamiento y los 2.5 s de espera abarcan exactamente 100 ticks. El contador entero de ticks mantiene exacto el límite de 8 ticks de movimiento e inmunidad. Mientras es positivo, la X voluntaria se reemplaza por `400 * facing` (80 px durante 8 ticks con X recibida neutra), y se ignoran la dirección, los saltos, las bajadas, los ataques y nuevas solicitudes de Dash, incluido un ataque enviado en el tick de activación. La X recibida sigue decayendo por separado; la velocidad vertical, la gravedad y la cuota de salto aéreo no se alteran, por lo que se permite usar Dash en el aire.

`collide-platforms` recibe la dirección del Dash. Un contacto con una sólida cuya normal se oponga a esa dirección establece `:dash-stopped? true` y consume el resto del recorrido de ese tick; los ticks de Dash posteriores usan X voluntaria cero hasta el plazo original, de modo que una detención temprana nunca acorta el bloqueo de entrada ni la inmunidad. Las partes superiores planas, las correcciones de esquina hacia adelante y las reglas unidireccionales de semisólidas no detienen el recorrido. En el tick posterior al Dash, solo la X voluntaria se acota a 220 antes de la aceleración o la fricción ordinarias. Una caída fuera de límites limpia el Dash activo. El enfriamiento pertenece al cuerpo físico, por lo que una reaparición comienza con el Dash listo. El modo sin conexión aplica las mismas reglas en cada tick local.

El Canvas dibuja dos trazos neutros cortos detrás de un cuerpo en Dash, y cada fila del panel muestra «Dash listo», «Dash activo» o «Dash en N s» con segundos redondeados hacia arriba.

## Captura y colgado en el borde de la plataforma principal

`src/clojure_arena/ledge.cljc` modela la captura y la acción de colgar en las dos esquinas superiores de `:main`, `(170, 280)` y `(630, 280)` (sin agarres en semisólidas ni en la parte inferior). La captura requiere un cuerpo activo y sin bloqueo inicial (`not :spawn-locked?`), movimiento no ascendente (`vy >= 0`), `:ledge-grab-available? true`, ningún Dash activo, ninguna preparación de Nova (incluido su tick de detonación), ninguna excepción para bajar a través y entrada horizontal neutra o hacia la plataforma (mantener hacia afuera impide la captura). El movimiento no ascendente se comprueba tanto en el cuerpo final como en cada segmento candidato (`y1 >= y0`), de modo que un cuerpo en ascenso desviado por un contacto no pueda agarrarse.

`ledge/sweep-capture` evalúa los `:segments` exteriores resueltos tras colisiones provenientes de `collide-platforms-with-segments` antes de las comprobaciones de caída fuera de límites, exigiendo distancia de centro a esquina `<= 32` px, `top <= y <= top + 32` y `x <= left - radius` / `x >= right + radius`. La captura elegible más temprana trunca el recorrido restante, ancla el cuerpo en `(154, 296)` (izquierda) o `(646, 296)` (derecha), limpia la velocidad y el movimiento recibido, establece `:ledge-side`, `:ledge-hang-ticks-left 40` y `:ledge-grab-available? false`, y suspende la gravedad.

Mientras está colgado, se rechazan los ataques cuerpo a cuerpo y las nuevas habilidades, continúan los temporizadores existentes y el historial de atribución, y no se otorga inmunidad, curación ni salto aéreo. La permanencia colgado expira tras `40` ticks posteriores, liberando al cuerpo desde el anclaje con `vy = 0` y reanudando la gravedad. Una pulsación nueva de `S` (con prioridad sobre `W`) o mantener el movimiento hacia afuera libera a un cuerpo colgado desde el anclaje con `vy = 0` y reanuda la gravedad, ocupando el primer lugar en el orden de locomoción (soltar/subir desde borde, bajar a través con `S`, salto con `W`, Dash). Cada liberación (por expiración, `S`, mantener hacia afuera o cancelación al subir) ejecuta entonces un tick de física normal: la intención horizontal aceptada actualiza la orientación y acelera desde el reposo.

Una pulsación nueva de `W` mientras está colgado inicia desde el anclaje una subida de `0.20` s en dos etapas (`8` ticks posteriores: `0.10` s subiendo por fuera del lateral y `0.10` s cruzando a la altura de la parte superior con soporte) que termina en `(186, 264)` o `(614, 264)` únicamente cuando `ledge/climb-path-clear?` confirma que tanto el recorrido como el destino están libres de obstáculos `:solid` (los intentos de subir bloqueados mantienen al jugador colgado con su plazo original, mientras que una subida iniciada finaliza incluso si el plazo de colgado hubiera expirado a mitad de la subida). Completarla actúa como un aterrizaje sobre una plataforma real, restaurando `:air-jumps-left 1` y `:ledge-grab-available? true`. Durante la subida, `S` o mantener hacia afuera cancelan antes de avanzar el paso de ese tick, liberando desde la posición actual sin devolverlo al anclaje, limpiando el movimiento voluntario y reanudando la física normal. Subir rechaza el cuerpo a cuerpo y las nuevas habilidades y permanece vulnerable; un golpe no bloqueado libera el estado de colgado o de subida y aplica porcentaje e impulso normales, mientras que un impulso bloqueado por `Q` conserva el estado del borde. Solo un aterrizaje sobre una plataforma, una reaparición o una caída fuera de límites restauran `:ledge-grab-available? true`; el fin de la partida limpia cualquier estado activo de borde.
