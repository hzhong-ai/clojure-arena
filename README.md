# Clojure Arena

Juego de plataformas y pelea en el navegador para 2–4 jugadores conectados, escrito en Clojure (servidor autoritativo en la JVM) y ClojureScript (cliente en Canvas) con simulación inmutable compartida (`.cljc`). Proyecto final del curso de Lenguajes de Programación.

## Ejecutar en Ubuntu

Pasos para Ubuntu 22.04 / 24.04:

1. Instalar Java 21+ y herramientas base:
   ```sh
   sudo apt update && sudo apt install -y openjdk-21-jdk curl git rlwrap bash
   ```
2. Instalar Clojure CLI (instalador oficial):
   ```sh
   curl -L -O https://github.com/clojure/brew-install/releases/latest/download/linux-install.sh && chmod +x linux-install.sh && sudo ./linux-install.sh && rm -f linux-install.sh
   ```
3. Instalar Node.js 22+ (NodeSource):
   ```sh
   curl -fsSL https://deb.nodesource.com/setup_22.x | sudo -E bash - && sudo apt install -y nodejs
   ```
4. Instalar pnpm 12.17.0 (fijado en `package.json`):
   ```sh
   sudo npm install --global pnpm@12.17.0
   ```
5. Instalar `just` (instalador oficial):
   ```sh
   curl --proto '=https' --tlsv1.2 -sSf https://just.systems/install.sh | sudo bash -s -- --to /usr/local/bin
   ```
6. Clonar el repositorio, compilar el cliente e iniciar el servidor:
   ```sh
   git clone https://github.com/nowuX/clojure-arena.git
   cd clojure-arena
   just setup
   just build
   just server 127.0.0.1 8082
   ```
7. Abrir `http://127.0.0.1:8082/` en dos pestañas o navegadores (2–4 jugadores; un quinto es rechazado y con uno solo espera a un segundo jugador). Para otros dispositivos en la red, ejecutar `just server 0.0.0.0 8082` y abrir `http://<IP-del-equipo>:8082/`.

## Con Docker (opcional)

```sh
docker build -f deploy/Dockerfile -t clojure-arena .
docker run --rm -p 8082:8082 clojure-arena
```

Abrir `http://127.0.0.1:8082/`. El archivo [deploy/compose.yaml](deploy/compose.yaml) está preparado para un servidor con una red externa `proxy`.

## Controles

| Entrada | Acción |
| --- | --- |
| `A` / `D` | Moverse |
| `W` | Saltar / salto extra en el aire / subir desde un borde |
| `S` | Bajar de una plataforma semisólida / soltar un borde |
| Clic principal en la arena | Golpe |
| `Shift` | Dash |
| `Q` | Anti-empuje |
| `E` | Reducir porcentaje (−30 %) |
| `R` | Lanzar granada |
| `F` | Nova (con carga en 100) |

## Pruebas

- `just check`: pruebas JVM, pruebas Node y build optimizado aislado.
- `just test-server`: pruebas del servidor y la simulación en la JVM.
- `just test`: pruebas del cliente y la simulación en Node.

## Documentación

El manual del lenguaje está en español; la documentación técnica está en inglés.

- [Manual de Clojure/ClojureScript](docs/language-guide.md)
- [Especificación del juego](docs/game-specification.md)
- [Arquitectura](docs/architecture.md)
- [Simulación](docs/simulation.md)
- [Combate](docs/combat.md)
- [Partidas](docs/matches.md)
- [Red y protocolo](docs/networking.md)
- [Desarrollo y comandos](docs/development.md)
- [Sistema de diseño](docs/design-system.md)
- [Hoja de ruta de implementación](docs/implementation-roadmap.md)

## Licencia

MIT; ver [LICENSE](LICENSE). Proyecto original e independiente sin afiliación con ninguna editorial ni titular de marcas; ver [NOTICE](NOTICE).
