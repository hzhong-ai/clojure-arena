# Design system

## Visual rule

Use a monochrome interface. Hue is reserved for player bodies and the compact
identity swatches beside their IDs. Everything else uses neutral grayscale:
page, canvas background, solid/semisolid platforms, cards, borders, controls,
focus rings, selection outlines, text, results, protection, and connection states.

Do not use purple or blue-tinted surfaces, colored gradients, decorative colored
accents, or semantic red/green/yellow status backgrounds. Platform type is shown
with solid fill versus outline, not different hues. Player colors do not become
card fills, selection borders, body shadows, or control accents.

## Neutral palette

| Token | Value | Role |
| --- | --- | --- |
| `background` | `#101010` | Page and arena background |
| `surface` | `#181818` | Panels and controls |
| `surface-raised` | `#242424` | Player rows and result entries |
| `border` | `#484848` | Panel edges and dividers |
| `muted` | `#b3b3b3` | Secondary text |
| `text` | `#f2f2f2` | Primary labels and controlled-player marker |
| `platform` | `#9c9c9c` | Solid fill and semisolid outlines |

All neutral hex values have equal red, green, and blue channels. Keep the first
page plain; introduce additional spacing, cards, and responsive refinements only
when their checkpoint needs them. Use a system font, visible focus indicators,
readable contrast, and short Spanish labels.

## Player identity

Use four distinct body colors, allocated by the server once networking exists:

| Identity | Body / swatch color |
| --- | --- |
| `:cyan` | `#22d3ee` |
| `:crimson` | `#e11d48` |
| `:amber` | `#f59e0b` |
| `:green` | `#4ade80` |

Use IDs and text alongside swatches; color alone must never carry identity.
Facing dots, the `Tú` label, protection rings, and the controlled row's border
remain white/gray, including when the player has a colored body. A waiting or
inactive player keeps its identity row without an arena body.

## Responsive presentation

The simulation and Canvas backing size stay 800 × 480. CSS scales the canvas proportionally to available width. Wrap
long IDs and server addresses. Player rows and result standings wrap without
horizontal page overflow. `#controls` visibly lists `A`/`D`, `W`/`S` (jump,
semisolid drop, ledge climb/release), `Shift`, `Q`, `E`, `R`, `F`, and
primary click. No touch controls or new input mechanics are implied by
small-screen support.

### Retained HUD layout

- Each `.player-row` retains 12 direct child spans (13 elements total including `.nova-bar-fill`) per player ID: `.player-swatch` (only colored element), ID, percentage, stocks, state (`Activo`, `Colgado`, `Escalando`, `Cargando Nova`, `Protegido N s`, `Reapareciendo en N s`, `Eliminado`, `Esperando próxima partida`, `Esperando jugadores`, `Esperando inicio`, or `Observador · próxima partida`), `Shift`/`Q`/`E`/`R` readiness/cooldowns, `Eliminaciones: N · Autocaídas: M`, and the monochrome `Nova` label + `.nova-bar` (`#101010` track, `#484848` border, `#f2f2f2` fill, `flex: 0 0 auto`).
- `#match-standings` renders final standings with the same monochrome `.player-row` styling and per-contender `Eliminaciones: N · Autocaídas: M` attribution.
- Movement-only updates and fractional timer ticks within the same displayed second or tenth perform zero DOM writes; waiting and eliminated rows stay mounted and unchanged across identical frames.
- At phone widths (`320–480 px`), `.player-row` uses `min-width: 0; max-width: 100%; flex-wrap: wrap; overflow-wrap: anywhere` and expands to `width: 100%` under `@media (max-width: 480px)` to prevent horizontal overflow.

## Cue vocabulary

All Canvas cues use neutral grayscale tokens (`#f2f2f2`, `#b3b3b3`, `#9c9c9c`,
`#484848`) and restore any modified Canvas state (`fillStyle`, `strokeStyle`,
`lineWidth`, `font`, `textAlign`, `textBaseline`, and `lineDash`) after drawing.
Inactive, waiting, and forfeited players emit zero bodies and zero cues.

| Cue | Token & style | Geometry |
| --- | --- | --- |
| Dash | `#b3b3b3`, `2 px` stroke | Two horizontal trailing streaks behind the body (`y ± 6`) |
| Nova windup | `#f2f2f2`, `2 px` stroke | Expanding solid circle toward `125 px` blast radius |
| Spawn protection | `#f2f2f2`, `2 px` stroke | Solid ring at `radius + 5` |
| Anti-knockback (`Q`) | `#f2f2f2`, `2 px` dashed `[4 4]` | Concentric dashed ring at `radius + 10` |
| Ledge hang / climb | `#f2f2f2`, `2 px` stroke | `:main` corner bracket and line from body to corner or climb target |
| Controlled player | `#f2f2f2`, `600 12px system-ui` | `"Tú"` centered at `y - radius - 8` |
| Projectile | `#f2f2f2` fill, `#9c9c9c` `1.5 px` stroke | Circle at projectile radius |

### Layering order

`draw-world` renders layers back-to-front so overlapping states stay legible:

1. Arena background (`#101010`) and platforms (`#9c9c9c` fill or `2 px` outline).
2. Per `drawable-player?`: dash streaks, Nova windup outline, player body + facing dot + protection ring, ledge cue, `Q` dashed ring, and `"Tú"` label.
3. Live projectiles drawn after all players so grenades remain visible over overlapping bodies.
