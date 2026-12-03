# Especificación del juego

Clojure Arena es un juego de plataformas y pelea en el navegador para 2 a 4
jugadores. El servidor en Clojure/JVM corre la simulación a 40 Hz (0.025 s por
tick) y el cliente en ClojureScript dibuja la partida en un Canvas HTML5 con
interfaz monocroma donde el color identifica a cada jugador. Sin servidor corre
en modo local controlando a `:player-1`.

## Escenario y sala

- **Arena:** Canvas de 800 x 480 px con la plataforma sólida `:main` y tres
  semisólidas (`:left`, `:right`, `:upper`) atravesables desde abajo o los lados.
  Salir por completo de los límites (`-80`, `880`, `-160`, `560`) cuenta como
  caída fuera de límites.
- **Sala:** admite hasta 4 conexiones WebSocket, cada una con ID monótono
  (`:player-N`) y color libre (`:cyan`, `:crimson`, `:amber`, `:green`); la
  quinta recibe `:room-full`. Todos comparten física y habilidades; los detalles
  de sesiones y red están en [red.md](red.md).

## Controles y movimiento

Cada cuerpo es un círculo de 16 px de radio con bloqueo inicial al aparecer o
reaparecer hasta aterrizar en una plataforma. Las acciones actúan una vez por pulsación.

- **`A` / `D`:** moverse a los lados (hasta 220 unidades/s) y orientarse.
- **`W` / `S`:** `W` salta y da 1 salto aéreo recuperable al aterrizar; `S` baja
  por una semisólida sin gastarlo.
- **Dash (`Shift`):** 400 unidades/s durante 0.20 s (2.5 s de enfriamiento), con
  inmunidad mientras dura.
- **Borde:** cerca de las esquinas superiores de `:main` se puede colgar hasta
  1 s (1 agarre por aterrizaje); `W` sube y `S` suelta.

La física y las reglas de colisión y borde están en [simulacion.md](simulacion.md).

## Combate y habilidades

No hay barra de vida: los golpes suman porcentaje y aumentan el empuje.

- **Golpe (clic principal):** semicírculo frontal de 60 px (`+10 %`, 0.25 s de enfriamiento).
- **Anti-empuje (`Q`):** dura 5 s y evita nuevos impulsos, aunque suma porcentaje (10 s de enfriamiento).
- **Recuperación (`E`):** reduce el porcentaje un 30 % (12 s de enfriamiento; no aplica en 0 %).
- **Granada (`R`):** proyectil (1 activo por jugador, 13 s de enfriamiento) que detona
  al chocar o a los 1.5 s en 100 px de radio (`+35 %` y empuje radial).
- **Nova (`F`):** cuesta 100 de carga (por daño de golpe o granada y eliminaciones),
  prepara 0.25 s y detona en 125 px de radio (`+65 %` y empuje fuerte).

Las fórmulas de empuje, prioridades y carga están en [combate.md](combate.md).

## Vidas, partidas y victoria

- **Vidas y reaparición:** cada contendiente inicia con 3 vidas, 0 % y 2 s de
  protección al aparecer (bloquea daño y empuje, no caídas fuera de límites).
  Cada caída resta 1 vida; si quedan vidas reaparece a los 3 s en 0 % con
  enfriamientos reiniciados, y con 0 vidas queda eliminado hasta la próxima partida.
- **Fases:** 1 jugador espera; 2 a 4 inician una cuenta regresiva de 3 s hacia
  una partida de 180 s (3 minutos). Quien entra tarde observa sin cuerpo.
- **Victoria:** gana el último contendiente con vidas (si no queda ninguno, es
  empate). Si acaba el tiempo, gana quien tenga más vidas y luego menor porcentaje
  (si hay igualdad en el primer puesto, termina en empate). Luego hay una pausa entre partidas de 5 s con
  resultados antes de reiniciar (ver [partidas.md](partidas.md)).
