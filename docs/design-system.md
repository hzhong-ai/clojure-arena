# Sistema de diseño

## Regla visual

Usa una interfaz monocromática. El tono cromático se reserva para los cuerpos de los jugadores y las
muestras de color de identidad compactas junto a sus ID. Todo lo demás usa una escala de grises neutra:
página, fondo de Canvas, plataformas sólidas y semisólidas, tarjetas, bordes, controles,
anillos de foco, contornos de selección, texto, resultados, protección y estados de conexión.

No uses superficies con tintes morados o azules, degradados de color, acentos de color
decorativos ni fondos de estado semánticos rojos, verdes o amarillos. El tipo de plataforma se muestra
mediante relleno sólido frente a contorno, no con tonos diferentes. Los colores de los jugadores no se convierten en
rellenos de tarjetas, bordes de selección, sombras de cuerpo ni acentos de controles.

## Paleta neutra

| Token | Valor | Rol |
| --- | --- | --- |
| `background` | `#101010` | Fondo de la página y de la arena |
| `surface` | `#181818` | Paneles y controles |
| `surface-raised` | `#242424` | Filas de jugadores y entradas de resultados |
| `border` | `#484848` | Bordes de paneles y divisores |
| `muted` | `#b3b3b3` | Texto secundario |
| `text` | `#f2f2f2` | Etiquetas principales y marcador del jugador controlado |
| `platform` | `#9c9c9c` | Relleno sólido y contornos de plataformas semisólidas |

Todos los valores hexadecimales neutros tienen canales rojo, verde y azul iguales. Mantén la primera
página sencilla; introduce espaciado adicional, tarjetas y ajustes responsivos solo
cuando su hito lo requiera. Usa una fuente del sistema, indicadores de foco visibles,
contraste legible y etiquetas cortas en español.

## Identidad de jugadores

Usa cuatro colores de cuerpo distintos, asignados por el servidor una vez que exista la red:

| Identidad | Color de cuerpo / muestra de color |
| --- | --- |
| `:cyan` | `#22d3ee` |
| `:crimson` | `#e11d48` |
| `:amber` | `#f59e0b` |
| `:green` | `#4ade80` |

Usa ID y texto junto a las muestras de color; el color por sí solo nunca debe transmitir la identidad.
Los puntos de dirección, la etiqueta `Tú`, los anillos de protección y el borde de la fila controlada
permanecen en blanco o gris, incluso cuando el jugador tiene un cuerpo de color. Un jugador en espera o
inactivo conserva su fila de identidad sin cuerpo en la arena.

## Presentación responsiva

El tamaño de la simulación y del búfer de Canvas permanece en 800 × 480. CSS escala el Canvas proporcionalmente al ancho disponible. Ajusta en varias líneas
los ID largos y las direcciones del servidor. Las filas de jugadores y las clasificaciones de resultados se ajustan sin
desbordamiento horizontal de la página. `#controls` enumera de forma visible `A`/`D`, `W`/`S` (salto,
bajada de plataforma semisólida, escalar/soltar borde), `Shift`, `Q`, `E`, `R`, `F` y
clic principal. El soporte para pantallas pequeñas no implica controles táctiles ni nuevas mecánicas de entrada.

### Diseño de HUD con filas retenidas

- Cada `.player-row` retiene 12 elementos `span` hijos directos (13 elementos en total incluyendo `.nova-bar-fill`) por ID de jugador: `.player-swatch` (único elemento con color), ID, porcentaje, vidas, estado (`Activo`, `Colgado`, `Escalando`, `Cargando Nova`, `Protegido N s`, `Reapareciendo en N s`, `Eliminado`, `Esperando próxima partida`, `Esperando jugadores`, `Esperando inicio` u `Observador · próxima partida`), disponibilidad y enfriamientos de `Shift`/`Q`/`E`/`R`, `Eliminaciones: N · Autocaídas: M`, y la etiqueta monocromática `Nova` + `.nova-bar` (pista `#101010`, borde `#484848`, relleno `#f2f2f2`, `flex: 0 0 auto`).
- `#match-standings` muestra la clasificación final con el mismo estilo monocromático `.player-row` y la atribución `Eliminaciones: N · Autocaídas: M` por contendiente.
- Las actualizaciones de solo movimiento y los ticks fraccionarios de temporizador dentro del mismo segundo o décima mostrados realizan cero escrituras en el DOM; las filas en espera y eliminadas permanecen montadas y sin cambios entre fotogramas idénticos.
- En anchos de teléfono (`320–480 px`), `.player-row` usa `min-width: 0; max-width: 100%; flex-wrap: wrap; overflow-wrap: anywhere` y se expande a `width: 100%` bajo `@media (max-width: 480px)` para evitar desbordamiento horizontal.

## Vocabulario de señales visuales

Todas las señales en Canvas usan tokens neutros en escala de grises (`#f2f2f2`, `#b3b3b3`, `#9c9c9c`,
`#484848`) y restauran cualquier estado modificado de Canvas (`fillStyle`, `strokeStyle`,
`lineWidth`, `font`, `textAlign`, `textBaseline` y `lineDash`) después de dibujar.
Los jugadores inactivos, en espera y que abandonaron emiten cero cuerpos y cero señales.

| Señal | Token y estilo | Geometría |
| --- | --- | --- |
| Dash | `#b3b3b3`, trazo de `2 px` | Dos estelas horizontales detrás del cuerpo (`y ± 6`) |
| Preparación de Nova | `#f2f2f2`, trazo de `2 px` | Círculo sólido en expansión hacia el radio de explosión de `125 px` |
| Protección de reaparición | `#f2f2f2`, trazo de `2 px` | Anillo sólido en `radius + 5` |
| Anti-empuje (`Q`) | `#f2f2f2`, trazo discontinuo `[4 4]` de `2 px` | Anillo discontinuo concéntrico en `radius + 10` |
| Agarre / escalada de borde | `#f2f2f2`, trazo de `2 px` | Escuadra en la esquina de `:main` y línea desde el cuerpo hasta la esquina o el destino de escalada |
| Jugador controlado | `#f2f2f2`, `600 12px system-ui` | `"Tú"` centrado en `y - radius - 8` |
| Proyectil | Relleno `#f2f2f2`, trazo `#9c9c9c` de `1.5 px` | Círculo con el radio del proyectil |

### Orden de capas

`draw-world` renderiza las capas de atrás hacia adelante para que los estados superpuestos sigan siendo legibles:

1. Fondo de la arena (`#101010`) y plataformas (relleno `#9c9c9c` o contorno de `2 px`).
2. Por cada `drawable-player?`: estelas de Dash, contorno de preparación de Nova, cuerpo del jugador + punto de dirección + anillo de protección, señal de borde, anillo discontinuo de `Q` y etiqueta `"Tú"`.
3. Proyectiles activos dibujados después de todos los jugadores para que las granadas sigan siendo visibles sobre cuerpos superpuestos.
