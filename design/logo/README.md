# Escale app icons

Escale is a stopover for people who run their own services. The mark should suggest a place to enter, spend a moment and leave. Its smallest uses are a launcher tile, a notification and a widget preview. The brief calls for the graphite palette, a cobalt accent and a silhouette that survives a single Android tint.

| At 48 px | Design | Rationale |
| --- | --- | --- |
| <img src="doorway.svg" width="48" height="48" alt=""> | [Doorway](doorway.svg) · default | An open door leans out of an arch. The slanted leaf makes the entrance legible even in the status bar. |
| <img src="mooring.svg" width="48" height="48" alt=""> | [Mooring](mooring.svg) | A diagonal rope cuts across a dockside bollard, the place a boat ties up for a short stay. |
| <img src="waypoint.svg" width="48" height="48" alt=""> | [Waypoint](waypoint.svg) | Two bends meet at a single station on a route that continues beyond the stop. |
| <img src="landing.svg" width="48" height="48" alt=""> | [Landing](landing.svg) | A sideways arch and a short landing form Escale’s initial. |
| <img src="pixel.svg" width="48" height="48" alt=""> | [Pixel](pixel.svg) | A stepped lowercase e keeps the square corners and open counter of the previous pixel mark. |

## Selection and critique

An arch, a berth, a route and a letter each suggested a different silhouette. A key, plug and shield read as VPN controls. A ferry window lost its frame at small sizes. Doorway was the clearest sign of arrival. Its right leaf projects below the jamb so that it still looks open in one colour.

The first Mooring leaned like an anvil. Broadening the cap and cutting a parallel rope gap made the post upright. The first Waypoint had a loose dot beside the path. Joining a hollow station to the two curves kept it visible at 16 px. Landing gained a rounded spine to carry the arch into the E. Pixel uses seven-unit steps so its narrowest opening stays visible in reverse.

## Reproduction

The SVGs show the central 72 units of a 108-unit adaptive layer. Each has a full-bleed background and a single foreground path. Android offsets the path by 22 dp on each axis. The furthest mark is within 33 dp of the centre. The launcher's mask determines the outside shape.

Use the supplied colour pairs. Cobalt is `#2D5BE3`, Graphite is `#17181A`, Paper is `#F9F9FA` and white is `#FFFFFF`. System icons use the foreground alpha. Inside the app, Doorway takes the theme’s ink or accent. Keep one jamb-width of space between a freestanding mark and neighbouring type. Set the name in Geist.

The size review covered 48, 24 and 16 px, dark and light fields, circular masks and a single ink. Android’s notification version places just under 20 dp of white artwork on a transparent 24 dp canvas. Older design files are in [archive](archive/).
