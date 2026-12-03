# Desarrollo

Requiere Java 21+, Clojure CLI, Node 22+, pnpm 12.17.0 y just.
Las versiones de las dependencias y el archivo de bloqueo de pnpm están fijados.

## Ejecutar la arena compartida

```sh
just setup
just build
just server 127.0.0.1 8082
```

Abre http://127.0.0.1:8082/ en cada navegador. Cada socket aceptado se convierte en
un jugador independiente en la única sala de ese servidor; se admiten cuatro como máximo.
`GET /health` comprueba la disponibilidad HTTP; no demuestra que exista el paquete JS ni
que un navegador haya recibido una identidad o instantánea de estado.

Para otro dispositivo, obtén la dirección del equipo servidor con `tailscale ip -4`,
ejecuta `just server <TAILSCALE_IP> 8082` y abre `http://<TAILSCALE_IP>:8082/`.
Enlazar el socket y hacer una solicitud HTTP en el equipo servidor no demuestran acceso remoto.

## Desarrollo con el servidor de juego

Ejecuta estos comandos en terminales separados, usando la misma dirección de host:

```sh
just dev 127.0.0.1
just server 127.0.0.1 8082
```

Abre `http://127.0.0.1:8081/?server=http://127.0.0.1:8082`.
Para Tailscale, reemplaza ambas direcciones de host por `<TAILSCALE_IP>`.
El observador de cambios (shadow-cljs watch) sirve los recursos en 8081; el servidor de juego controla `/ws` en 8082. Acceder simplemente a
`:8081/` no tiene servidor de juego y recurre al modo local. HTTP(S) en `server`
se traduce a WS(S); no incluyas una URL `ws://` en ese parámetro de consulta.

La JVM sirve archivos existentes y nunca compila ClojureScript. Un build optimizado
aislado no reemplaza `public/js`:

```sh
just build '{:output-dir "/tmp/clojure-arena-sequential-release/js"}'
```

## Modo sin conexión

Ejecuta `just dev` y abre http://127.0.0.1:8081/ sin parámetro de consulta `server`.
El observador de cambios no tiene un WebSocket de juego, por lo que el estado informa del modo local y
del endpoint intentado. Este entorno de pruebas controla a player-1 con oponentes neutros;
tiene vidas y reapariciones, pero no reloj de partida compartido, ganador ni revancha.
Si hay algún servidor de juego ejecutándose por separado, omite su origen en la consulta
para mantener esta página en modo sin conexión.

## Verificar

```sh
just test-server
just test
just check
```

`test-server` descubre pruebas de JVM y código compartido, incluidas comprobaciones reales y acotadas de HTTP/WebSocket
con puertos efímeros y limpieza controlada. `test` compila y ejecuta pruebas en Node
con dobles de EventTarget, RAF y DOM/Canvas. `check` ejecuta ambas suites y un
build optimizado en `/tmp/clojure-arena-sequential-check/js`; un argumento de directorio
opcional cambia esa salida aislada. Ninguno de estos comandos inicia un servidor de desarrollo
persistente ni demuestra los píxeles nativos de Canvas, el foco o el acceso desde otro dispositivo.

Usa [Verificación multijugador](multiplayer-verification.md) para cuatro navegadores,
rechazo del quinto cliente, reconexión y comprobaciones remotas, o
[Verificación de la simulación](simulation-verification.md) para el entorno de pruebas sin conexión.

Para CI o un observador de cambios de desarrollo iniciado por el usuario, prefiere un destino de build optimizado aislado:
`just check /tmp/clojure-arena-sequential-release/js`. Este comando no
reemplaza la salida observada de `public/js` ni inicia un servicio persistente. La instalación de
dependencias utiliza el grafo fijado de pnpm; la compilación de pruebas y builds resuelve las
dependencias fijadas de la JVM según sea necesario.
