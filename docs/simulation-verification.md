# Verificación de la simulación

Una pasada en Node o un build optimizado comprueba únicamente su propio límite. La lista de verificación en navegador que aparece abajo es una guía manual, no un informe de que se hayan ejecutado pruebas en navegador nativo. Véase la [guía de desarrollo](development.md) para los requisitos previos y el detalle de los comandos.

## Comprobaciones automatizadas

Usa [Desarrollo](development.md#verificar) para los comandos de Node, JVM y build optimizado. Los casos de prueba en Node verifican aceleración/fricción, bloqueo inicial, soporte, consumo de salto/bajada, cadencia de fotogramas, limpieza, contactos en su trayectoria, selección de objetivos cuerpo a cuerpo y empuje. Los casos de prueba del cliente usan EventTarget, RAF controlado y dobles de DOM/Canvas; no prueban el foco nativo ni los píxeles de Canvas. Una compilación de build optimizado comprueba la compatibilidad del compilador, no el arranque ni la apariencia en navegador.

## Lista de verificación en navegador nativo

Usa el [modo sin conexión](development.md#modo-sin-conexión) en el host del servicio.

- Confirma que aparece `Arena lista.` con el fondo oscuro, la plataforma principal rellena, tres semisólidas con contorno neutro y cuatro cuerpos de jugador distintos (cian, carmesí, ámbar y verde), cada uno con un punto blanco de orientación.
- En la primera caída, mantén D y pulsa W. El jugador debe permanecer en su X de aparición y no debe saltar. Tras aterrizar en la parte superior de la plataforma, los controles se desbloquean; la solicitud W anterior no debe reproducirse. Mantener D debe comenzar el movimiento en el tick siguiente.
- Mantén D, suéltala y luego invierte con A. Comprueba la aceleración y el frenado gradual. Mantén ambas teclas a la vez y comprueba el frenado neutro.
- Camina más allá de cualquiera de los extremos de la plataforma y confirma que se reanuda la caída. Una pulsación nueva de W tras salir de un extremo puede usar el único salto aéreo. Una salida completa de los límites de salida gasta una oportunidad; los supervivientes regresan tras tres segundos de simulación.
- Suelta W y luego haz una pulsación nueva de W con soporte en el suelo. Confirma un salto desde el suelo. En el aire, haz otra pulsación nueva de W y confirma un salto aéreo. Una tercera pulsación nueva no debe lanzar al jugador ni quedar guardada para más tarde.
- Aterriza sobre la plataforma y confirma que una pulsación nueva de W puede volver a saltar. Esto comprueba que un aterrizaje sobre una plataforma restaura la cuota de salto aéreo.
- Mientras mantienes una dirección o con una solicitud pendiente de W/S/clic, cambia el foco fuera de la página. Confirma que perder el foco limpia las direcciones mantenidas y todas las acciones pendientes. Repite el inicio y la detención mediante el flujo de trabajo de desarrollo y comprueba que no haya respuestas duplicadas de entrada ni bucles de animación duplicados.

Un navegador puede verificar el orden de eventos, el comportamiento del foco, el `requestAnimationFrame` nativo y la salida visible en Canvas. Los dobles de Node no pueden comprobar esos comportamientos. Usa pruebas automatizadas deterministas para construcciones de contacto lateral, inferior y de esquina que no son prácticas de reproducir mediante este bucle de juego local.

## Comprobaciones de múltiples plataformas

- Muévete hacia un contorno lateral y salta a través de él desde abajo. En el descenso, aterriza sobre su parte superior y haz otro salto desde el suelo. Usa el salto aéreo adicional para alcanzar el contorno superior.
- Sal de cada semisólida despacio y a máxima velocidad por ambos extremos. El círculo debe empezar a descender alrededor del extremo superior en lugar de penetrar la plataforma rectangular o engancharse a una pared lateral.
- Las pruebas automatizadas aíslan la plataforma principal para las pruebas iniciales de movimiento; las pruebas de semisólidas y de escena ejercitan por separado la escena completa de cuatro entradas.

## Comprobaciones para bajar a través

- En cada una de las tres semisólidas, pulsa S brevemente: el cuerpo empieza a caer bajo la gravedad normal. Pulsar S sobre la sólida principal mantiene el soporte; una W simultánea igualmente salta desde esa sólida. Sobre una semisólida, W/S simultáneas hacen bajar a través en lugar de saltar.
- Mantén S pulsada tras caer sobre otra plataforma. Debe mantener el soporte hasta una pulsación nueva de S. Solo se ignora la semisólida que originalmente daba soporte.
- Baja parcialmente a través de una plataforma pequeña, suelta S y luego pulsa W mientras quede el salto aéreo. Elévate por encima de ella y vuelve a descender sobre su parte superior.
- Pulsa S y pierde el foco antes del siguiente tick: la bajada pendiente se descarta. Las pruebas automatizadas prueban además el cruce de cuerpo completo, ID ausentes, contactos coincidentes e intercepción de sólidas o semisólidas inferiores.

## Comprobaciones de registros de jugador

Los cuatro cuerpos caen y se desbloquean tras aterrizar. A/D, W, S y el clic principal controlan solo al cian `:player-1`; los demás registros de prueba reciben entrada neutra. Sus saltos, bloqueos y excepciones para bajar a través permanecen independientes. Estos registros son locales, no conexiones de red.

Las pruebas automatizadas con registro de llamadas dibujan de uno a cuatro registros de jugador sin modificar el mundo. Las pruebas puras ejercitan entradas independientes simultáneas, ID ausentes y desconocidos, entradas nil y orden invertido del mapa. Las pruebas de eventos del cliente verifican que los controles lleguen solo a `:player-1` y nunca lo creen si está ausente.

## Comprobaciones de orientación

- Tras desbloquearse, mantén D y luego invierte a A. El punto se mueve a la izquierda en cuanto se acepta A, antes de que el impulso hacia la derecha frene por completo.
- Suelta ambas teclas, mantén A/D juntas o quita el foco: la última orientación se mantiene durante el frenado y la caída. Saltar, bajar a través y aterrizar la conservan.
- Recarga y mantén A durante la caída inicial. El punto permanece a la derecha durante el primer tick de aterrizaje; mantener A lo gira a la izquierda en el tick siguiente.
- Los otros tres registros de prueba conservan su propia orientación inicial a la derecha. Las pruebas puras automatizadas conducen además a varios jugadores con intenciones opuestas y cambian la velocidad de forma independiente. Un Canvas de registro comprueba la ubicación del punto y su color neutro; los píxeles nativos siguen siendo una comprobación manual.

## Comprobaciones de combate local

- Deja aterrizar los cuatro cuerpos. Cian es el único jugador controlado. Pulsa A brevemente para orientarte hacia el verde y luego haz clic principal dentro de la arena mientras sus centros estén a 60 px o menos. El verde suma 10 puntos porcentuales y sale lanzado hacia la izquierda y arriba. La fila del panel coincide con su ID/color y conserva el porcentaje tras aterrizar.
- Mantener el puntero no repite el ataque. Vuelve a hacer clic solo tras 0.25 segundos de simulación. Un clic temprano se descarta; se necesita un clic nuevo una vez disponible. Reposiciónate y repite para observar una fuerza de lanzamiento creciente y valores por encima de 100.
- Un clic fuera del Canvas o con un botón secundario no tiene efecto. Un clic durante la caída con bloqueo inicial no puede guardarse hasta aterrizar. Haz clic y luego pierde el foco antes del siguiente tick: la solicitud pendiente se descarta.
- Salta y haz clic a la vez con los controles desbloqueados. Sobre una semisólida con soporte, S/W/clic a la vez baja a través en lugar de saltar mientras solicita cuerpo a cuerpo de forma independiente.
- Camina o salta hacia las semisólidas superiores, oriéntate hacia un cuerpo cercano y golpea. Observa su trayectoria a través de superficies unidireccionales y su aterrizaje posterior. Los registros supervivientes regresan tras tres segundos de simulación con porcentaje reiniciado y protección de reaparición de dos segundos. Al llegar a cero oportunidades, recargar restaura el modo sin conexión.

Las pruebas automatizadas ejercitan clics mediante `EventTarget`, `game/step` real y RAF controlado a distintas cadencias de fotogramas. Los dobles de DOM/Canvas de registro comprueban el mundo y los valores mostrados en el mismo fotograma. Las pruebas puras cubren golpes simultáneos opuestos, proyección contra paredes y esquinas tras golpes reales, saltos rechazados o válidos, y ascenso, aterrizaje y bajada en semisólidas. Estas pasadas no comprueban puntero nativo, foco, píxeles de Canvas ni comportamiento entre dispositivos; esas siguen siendo comprobaciones manuales.

## Comprobaciones de vidas, reaparición y protección

- Camina fuera de la arena lo suficiente para que el círculo completo cruce un límite de salida. La fila pierde exactamente una oportunidad, conserva el porcentaje y muestra la cuenta regresiva de tres segundos para reaparecer; su cuerpo está ausente durante esa espera.
- Al regresar, verifica 0%, punto de reaparición original, orientación a la derecha, un salto aéreo y controles bloqueados hasta aterrizar sobre la parte superior. Mantener A/D comienza solo tras aterrizar; pulsos anteriores de W/S o clic no deben reproducirse. El tick de regreso tampoco mueve el cuerpo.
- Durante el anillo neutro de dos segundos, los golpes entrantes no cambian ni el porcentaje ni el impulso. Cuando desaparece, un nuevo golpe válido funciona. Un jugador protegido puede atacar tras aterrizar y aún puede perder una vida al salir.
- Repite hasta llegar a cero oportunidades. La fila permanece en «Eliminado» sin cuerpo ni temporizador, y no puede golpear ni ser golpeado. Estas comprobaciones del modo sin conexión no tienen resultado de partida; usa [Verificación multijugador](multiplayer-verification.md) para las comprobaciones de victoria y revancha en páginas conectadas.

Las pruebas automatizadas de límites comprueban los ticks 119/120 de reaparición, los ticks 79/80 de protección, salidas completas y parciales en cada límite, salidas y ataques simultáneos, temporizadores independientes y esquemas exactos de instantáneas de estado en JVM y ClojureScript.

## Lista de verificación de presentación

- En el modo sin conexión, verifica que el cuerpo cian tenga una etiqueta neutra `Tú` y que su fila de identidad tenga un borde de selección neutro. Un cuerpo inactivo no tiene etiqueta flotante, mientras que su fila sigue siendo identificable.
- En anchos de ventana de escritorio y de 320/375 px, comprueba el escalado proporcional del Canvas, controles legibles, tarjetas y direcciones ajustadas en varias líneas y ausencia de desbordamiento horizontal de la página. La superficie de respaldo permanece en 800 × 480; el tamaño CSS no cambia las coordenadas del juego.
- Verifica que los ID, muestras de color, porcentajes, oportunidades y etiquetas de ciclo de vida sigan siendo legibles. Todos los colores que no sean de identidad (incluidos protección, selección, resultados, plataformas e indicadores de foco) deben mantenerse en escala de grises.

Las regresiones de conteo DOM comprueban filas conservadas, escrituras sin cambios, normalización de color CSS, reemplazo de membresía o contenedor y relojes redondeados. Estas miden efectos de presentación en Node; la maquetación nativa y el comportamiento de lectores de pantalla siguen siendo comprobaciones manuales.

## Comprobaciones de habilidades y bordes

- En el modo sin conexión o en partida conectada, prueba `Shift` (Dash + 2.5 s de espera), `Q` (5 s de anti-empuje + 10 s de espera), `E` (reducción de porcentaje de 30 % + 12 s de espera), `R` (arco/detonación de granada de impulso + 13 s de espera) y `F` (preparación de Nova de 0.25 s con carga de 100 y explosión de 125 px), además de la captura de borde en las esquinas de `:main` (colgar durante `40` ticks, subir en dos etapas con `W`, soltar con `S` o hacia afuera).
- Las pruebas automatizadas de `just check` verifican límites exactos de ticks, órdenes de prioridad y retención del DOM; los píxeles nativos de Canvas, el foco y la sensación de juego siguen siendo comprobaciones manuales en prueba de juego (véase [Verificación multijugador](multiplayer-verification.md#lista-manual-de-balance)).
