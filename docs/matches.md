# Partidas compartidas

El mundo de la sala contiene datos públicos de `:match`, separados de la
membresía de transporte y del tick de sala que crece de forma monótona. Una
partida tiene un ID, una fase de la partida, un mapa de contendientes,
temporizadores de cuenta regresiva/en curso/pausa entre partidas y un resultado
capturado. Los tokens de conexión nunca entran en este mapa. Las conexiones
nuevas poseen registros de jugador en espera con cero vidas; los registros en
espera no tienen cuerpo, física ni combate. Los ticks en espera siguen
publicando instantáneas de estado y consumiendo entradas puntuales sin declarar
ganador a un jugador en solitario.

El entorno local sin conexión sigue llamando directamente a `game/step`. Las
salas conectadas llaman a `match/step`; solo una partida en curso hace avanzar
la simulación pura existente. Las transiciones de fase, la clasificación y los
reinicios son transformaciones puras de este mismo mundo.

## Inicio compartido

La segunda admisión inicia una cuenta regresiva completa de tres segundos;
quienes se unan durante la cuenta regresiva entran en el mismo inicio. Bajar de
dos jugadores la cancela. En el 120.º tick posterior de 25 ms, la sala captura a
los participantes actuales, incrementa el ID de la partida y reconstruye el
estado de fábrica con tres vidas y dos segundos completos de protección. Ese
tick de inicio no ejecuta física. Las entradas puntuales recibidas durante la
espera o la cuenta regresiva se descartan; la última dirección horizontal solo
puede surtir efecto tras el aterrizaje.

## Llegadas tardías

La admisión sigue usando un espacio libre y un ID y color nuevos. Durante las
fases en curso o finalizada se añade un observador en espera con cero vidas, sin
modificar la lista de contendientes fija. La simulación en curso recibe
únicamente a los jugadores de la lista de contendientes sin abandono, y luego
fusiona sus resultados en el mapa de jugadores asociados a cada conexión. Las
acciones puntuales de los observadores se descartan y no pueden afectar la
partida actual. Los observadores siguen contando para la capacidad de cuatro
conexiones.

## Salidas confiables

`remove-player` captura el último color, las vidas y el porcentaje de un
contendiente que sale y marca su entrada en la lista de contendientes como
abandono antes de la limpieza ordinaria de la sala. La desconexión y el tiempo
de espera agotado usan la misma ruta confiable de salida. La salida de un
observador solo elimina su titularidad. Los colores reutilizados reciben un ID
nuevo y no restauran al contendiente anterior. La salida no descuenta una vida
ni otorga crédito de eliminación. La salida de un contendiente también comprueba
si la partida ha quedado decidida.

## Reloj en curso

Un inicio establece 180 segundos. Solo los ticks en curso posteriores restan su
dt de simulación procesado y acotan los restos minúsculos a cero: 7200 ticks a
40 Hz. Las fases de espera, cuenta regresiva y finalizada congelan el tiempo de
juego. Los pulsos del planificador descartados bajo sobrecarga no hacen avanzar
el tiempo de simulación. El renderizado no tiene autoridad sobre este reloj. Al
llegar a cero, se resuelve el tick en curso completado.

## Resultados por último contendiente

Tras el movimiento, las salidas, los golpes y la captura de puntuaciones de la
lista de contendientes, los contendientes sin abandono a los que les queden
vidas siguen siendo elegibles, incluidos los que estén reapareciendo en ese
momento. Si queda uno, gana; si no queda ninguno, se produce un empate. La
salida confiable de un contendiente usa la misma resolución. `result-for`
calcula los hechos y `finish-if-decided` captura el resultado una sola vez. Los
ticks de fase finalizada congelan la física, los ataques, el ciclo de
vida/protección y el reloj en curso, mientras continúan los ticks de transporte y
las instantáneas de estado. Las salidas posteriores pueden actualizar los
metadatos de elegibilidad, pero nunca reescriben el resultado capturado.

## Clasificación por límite de tiempo

El vencimiento se resuelve después de la física, las pérdidas y los golpes de
ese tick. La resolución por último contendiente tiene prioridad. De lo
contrario, se clasifica por vidas restantes de forma descendente y luego por
porcentaje de forma ascendente. Un empate exacto en la mejor puntuación termina
en empate. Los abandonos se ordenan al final; el ID de jugador es solo un orden
estable de visualización y no puede desempatar una puntuación. El resultado
captura la clasificación ordenada, el ID y color del ganador y el motivo. La
validación vuelve a comprobar esos hechos capturados y los conserva incluso si
el ganador sale más tarde.

## Atribución de caídas fuera de límites

Las partidas en curso incrementan un entero `:simulation-tick` una vez por cada
tick en curso procesado (reiniciándose a `0` al inicio de la partida y
manteniéndose fijo fuera de `:running`). Cada lote elegible de golpes de
oponentes resuelto por `combat/resolve-hits` durante un tick en curso registra
`:last-hit-by` y `:last-hit-tick` en la víctima para el oponente cuyos golpes
sumaron más porcentaje en ese tick, desempatando los empates exactos mediante el
menor sufijo numérico `:player-N` (`:player-2` antes que `:player-10`). Los
impulsos bloqueados por `Q` siguen registrando atribución porque el porcentaje
aumenta; los golpes contra inmunidad (`protection-seconds-left` o Dash activo)
no registran ni sobrescriben el historial, la recuperación con `E` y la
activación de `Q` lo conservan, y la reaparición lo limpia mediante
`make-player`.

Antes de confirmar las actualizaciones de puntuación de los contendientes para
un tick, `match/step` comprueba cada contendiente activo sin abandono previo a
la pérdida que haya salido durante el tick: si su `:last-hit-tick` registrado
tiene como máximo `320` ticks procesados (`8` segundos) de antigüedad y el
propietario seleccionado sigue siendo un contendiente sin abandono, ese
propietario obtiene `+1` en `:eliminations` (sin recurrir a atacantes anteriores
si ese propietario abandonó); en caso contrario, el contendiente que salió
registra `+1` en `:self-falls`. Evaluar a partir de la lista de contendientes
común previa a la pérdida permite que los atacantes simultáneos en su última
vida obtengan crédito, mientras que los jugadores que salen en el mismo tick no
pueden obtener crédito de golpes cuerpo a cuerpo ni de granadas pendientes, y
los abandonos no suman en ninguno de los dos contadores. La clasificación final
`:standings` captura tanto `:eliminations` como `:self-falls` sin alterar el
criterio de victoria (vidas de forma descendente, luego porcentaje sin redondear
de forma ascendente y, finalmente, empate exacto).

## Presentación de solo lectura

Canvas omite los cuerpos en espera y de observadores. Las filas de jugadores
conservan todas las conexiones actuales, distinguiendo entre espera, cuenta
regresiva, observadores y contendientes eliminados. Las filas de contendientes y
las filas finales de `#match-standings` muestran
`Eliminaciones: N · Autocaídas: M` en texto neutro (`client/attribution-label`),
mientras que las filas de observadores no contendientes mantienen un elemento
span de atribución vacío. El panel de la partida muestra la cuenta regresiva
compartida, un reloj autoritativo mm:ss y el ganador/empate/motivo confirmado
junto con la clasificación ordenada. Los metadatos del ganador provienen del
resultado capturado, incluso tras una desconexión; el renderizado nunca calcula
un resultado local. El texto y los estados permanecen neutros, con los colores
de identidad restringidos a los cuerpos y a las pequeñas muestras de color.

## Partidas repetidas

Un resultado instala una pausa entre partidas completa de cinco segundos. Solo
los ticks de fase finalizada posteriores la consumen. En el 200.º tick posterior
de 25 ms, se reconstruyen todas las conexiones actuales como nuevos registros en
espera y se limpian el resultado y la lista de contendientes anteriores. Con al
menos dos conexiones se entra en una cuenta regresiva completa de tres segundos
sin consumirla en ese tick de reinicio; de lo contrario, se permanece en espera.
Los observadores y los jugadores eliminados entran al siguiente inicio con tres
vidas. Cada inicio incrementa el ID de la partida, mientras que los ID, los
colores, los sockets, el tick de la sala y el reloj único de la sala sobreviven
a los reinicios de partida. Las acciones puntuales nunca se repiten; la entrada
horizontal retenida sigue sujeta al bloqueo inicial del cuerpo recién creado. El panel muestra el temporizador compartido de la pausa entre partidas.

## Contrato de instantáneas y comandos

`:match` tiene los campos exactos `:id`, `:phase`, `:countdown-seconds-left`,
`:time-seconds-left`, `:intermission-seconds-left`, `:simulation-tick`,
`:result` y `:contenders`. Cada contendiente guarda color, vidas, porcentaje
acumulado, `:eliminations`, `:self-falls` y un indicador de abandono, mientras
que los registros de jugador llevan `:last-hit-by` y `:last-hit-tick` (ambos
`nil`, o bien un ID de atacante contendiente distinto de la víctima con un tick
no futuro en un jugador que no esté en espera). Un resultado contiene el motivo,
el ID y color del ganador (que pueden ser `nil`) y un vector ordenado de clasificación que
conserva esas eliminaciones y autocaídas capturadas. Los registros de espera y
de observadores conservan en `:players` sus ID asociados a la conexión. La lista
de contendientes permanece fija hasta el reinicio, incluidos los registros
capturados con abandono.

Solo las acciones confiables de la sala modifican este estado. Los clientes
siguen enviando únicamente tramas exactas de entrada y ping; no pueden emitir
comandos de inicio, ganador, reloj, reinicio, tick ni lista de contendientes. La
validación de esquema comprueba la coherencia entre la fase de la partida y los
temporizadores, las puntuaciones entre la lista de contendientes y los
jugadores, y el orden del resultado capturado sin evaluar el EDN recibido.

## Recorrido de un ciclo completo

Una salida durante una partida en curso consume una vida antes del combate. Si
quedan vidas, los ticks posteriores cuentan tres segundos, reconstruyen un
cuerpo nuevo bloqueado y otorgan dos segundos de protección. En caso contrario,
el cuerpo permanece eliminado. Se capturan las puntuaciones actualizadas de los
contendientes y se decide la victoria por último contendiente antes de
considerar la clasificación por reloj. Se congela el resultado confirmado
durante la pausa entre partidas de cinco segundos, luego se reconstruyen las
conexiones actuales y se inicia otra cuenta regresiva completa. Las instantáneas
de estado de la sala continúan a través de cada transición, incluidos los
jugadores en espera y los observadores.
