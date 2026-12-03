# Hoja de ruta

El proyecto se construyó por hitos incrementales, cada uno jugable y verificable sobre el anterior; todos están completos. Cada sección resume qué se espera observar en el juego al cerrarlo, mientras que el historial detallado paso a paso vive en el registro de Git.

## Hito 1: Personaje en movimiento sobre una plataforma

- La página inicia un Canvas monocromo con la plataforma principal sólida y un personaje controlado en pasos fijos de simulación a 40 Hz.
- El personaje se desplaza con aceleración y fricción horizontal (`A`/`D`), cae por gravedad y resuelve colisiones completas contra las caras y esquinas de la plataforma.
- Los controles se desbloquean tras el primer aterrizaje apoyado y permiten un salto desde el suelo más un salto aéreo (`W`), recuperado al volver a aterrizar.

## Hito 2: Varias plataformas y bajada por semisólidas

- La arena incorpora tres plataformas semisólidas sobre la principal, diferenciadas mediante contorno neutro dentro de la paleta monocroma.
- El personaje atraviesa las semisólidas desde abajo o por los costados, pero aterriza y se apoya en sus superficies y bordes superiores redondeados.
- Pulsar `S` sobre una semisólida permite bajar a través de ella conservando el salto aéreo disponible.

## Hito 3: Jugadores independientes y orientación

- La arena soporta hasta cuatro jugadores independientes por identificador y color propio, cada uno con física, saltos y desbloqueo separados.
- Las entradas se enrutan por jugador: en modo local solo responde el personaje controlado y los demás permanecen en reposo.
- Cada personaje recuerda su orientación izquierda o derecha según la intención horizontal aceptada y la indica con un punto neutro.

## Hito 4: Golpe local y empuje

- El clic principal sobre la arena ejecuta un golpe cuerpo a cuerpo con enfriamiento y resuelve cada ataque una sola vez sobre los rivales dentro del alcance frontal.
- Cada impacto suma porcentaje acumulativo sin tope y lo muestra en el HUD neutro debajo de la arena.
- El empuje escala con el porcentaje acumulado y se integra físicamente con el movimiento voluntario, los saltos y las colisiones.

## Hito 5: Arena compartida con servidor autoritativo

- El servidor JVM sirve la aplicación y gestiona una sala compartida por WebSocket con mensajes EDN validados para hasta cuatro conexiones simultáneas.
- Una única simulación autoritativa a 40 Hz procesa las entradas de cada conexión y publica instantáneas de estado sincronizadas que todos los clientes renderizan.
- Una quinta conexión recibe un rechazo persistente por sala llena, mientras el modo local sigue jugable sin conexión.
- Los cierres, recargas y sesiones vencidas se limpian automáticamente y liberan su plaza sin restaurar identidades anteriores.

## Hito 6: Vidas, reaparición y protección

- Cada caída fuera de límites descuenta una de las 3 vidas del jugador y lo pasa a reaparición o eliminado sin desconectarlo de la sala.
- Tras la espera de reaparición controlada por la simulación, el personaje reingresa limpio en 0 % con los controles bloqueados hasta aterrizar.
- Al reaparecer obtiene protección de reaparición temporal y visible frente a impactos entrantes, mientras el HUD refleja vidas y estado actual.

## Hito 7: Entrada a la partida, resultados y nuevas partidas

- Con 2 a 4 jugadores conectados, una cuenta regresiva compartida inicia la partida de contendientes; quienes ingresan después participan como observadores hasta la siguiente ronda.
- La desconexión de un contendiente se registra como abandono y puede definir la partida si solo queda un rival con vidas.
- La partida concluye por último contendiente en pie o al agotarse el reloj, ordenando la clasificación por vidas, menor porcentaje y empate exacto.
- El HUD muestra la fase, el reloj y el resultado fijado por el servidor antes de volver a espera o iniciar automáticamente una nueva cuenta regresiva si siguen conectados al menos dos jugadores.

## Hito 8: Diagnóstico, renderizado y pulido de interfaz

- El estado de conexión informa con claridad el modo local o compartido, el destino y los errores o cierres sin perder avisos terminales.
- Las filas del HUD se reutilizan y solo actualizan el DOM cuando cambian los valores visibles, manteniendo fluido el dibujo del Canvas.
- La interfaz monocroma responsiva destaca al jugador controlado (`Tú`), mantiene visible la ayuda de controles y reserva el color solo para los cuerpos y muestras de identidad.

## Hito 9: Intenciones de habilidades y poderes de movilidad y defensa

- Las teclas de habilidad se capturan como intenciones puntuales, se validan en el protocolo y se descartan mientras el jugador está inactivo.
- `Dash` (`Shift`) otorga un desplazamiento horizontal rápido con enfriamiento e inmunidad breve a impactos, utilizable en suelo o aire y detenido por muros sólidos.
- El anti-empuje (`Q`) suprime nuevos empujes durante su duración conservando la ganancia de porcentaje y el movimiento previo, con enfriamiento propio.
- La recuperación de porcentaje (`E`) reduce el porcentaje actual sin restaurar vidas ni alterar la velocidad, y se rechaza en 0 % sin gastar enfriamiento.

## Hito 10: Combate unificado y granada de impulso

- La resolución de combate unificada evalúa los impactos simultáneos de distintas fuentes sobre una misma instantánea de estado y calcula el empuje con el porcentaje final.
- La granada de impulso (`R`) lanza un proyectil balístico con enfriamiento, limitado a uno activo por jugador y retirado sin detonar si su dueño cae o abandona, o si termina la partida.
- La granada se evalúa a lo largo de su trayectoria y detona una sola vez al tocar superficies sólidas, la parte superior de semisólidas al descender, rivales o al expirar, y aplica porcentaje y empuje radial sin dañar a quien la lanzó. Si sale de los límites, desaparece sin detonar.

## Hito 11: Atribución de eliminaciones, carga de Nova y explosión Nova

- Cada caída fuera de límites acredita una eliminación al último atacante elegible dentro de la ventana reciente o registra una autocaída, mostrándolo en el HUD y en la clasificación final sin cambiar el criterio de victoria.
- La carga de Nova crece con el porcentaje infligido o recibido por golpe o granada y con las eliminaciones acreditadas, se conserva entre reapariciones y se reinicia en cada partida nueva.
- Al completarse la carga, `F` la consume, inicia una preparación visible que los golpes no interrumpen y detona una explosión radial Nova de alto porcentaje y empuje, cancelándose sin reembolso si el dueño cae, abandona o termina la partida.

## Hito 12: Recuperación en el borde de la plataforma principal

- Al caer junto a las esquinas superiores de la plataforma principal sin pulsar hacia afuera, el personaje puede agarrarse y colgar del borde una vez por aterrizaje, con tiempo acotado y sin inmunidad.
- Mientras cuelga, pulsar `W` inicia la maniobra para subir en dos etapas hasta quedar apoyado arriba y recuperar el salto aéreo y el agarre, siempre que el paso esté despejado.
- Pulsar `S`, mantener dirección hacia afuera o recibir un golpe sin protección ni anti-empuje suelta el borde o cancela la subida y devuelve el cuerpo a la física normal.

## Hito 13: Consolidación monocroma, verificación y guías

- Todas las señales visuales en el Canvas (habilidades, proyectiles, borde y estados) quedan unificadas en la paleta monocroma y restauran el estado de dibujo.
- El HUD consolidado presenta enfriamientos, barra de Nova, estados y eliminaciones o autocaídas en un diseño responsivo sin escrituras innecesarias del DOM.
- Las pruebas automatizadas cubren las mecánicas multijugador de extremo a extremo y las guías del repositorio quedan sincronizadas con el comportamiento final.

## Criterio de cierre

- Los 13 hitos están implementados y coinciden con la especificación del juego y el contrato visual monocromo.
- `just check` pasa completo (pruebas JVM, pruebas Node y build optimizado).
- La verificación en navegador real o desde otros dispositivos se registra y reporta por separado de las pruebas automatizadas.
