# Watchface design viewer

Open the existing standalone viewer, or reload it after a design change:

```sh
firefox '/home/mkosch/Projects/still./src/.build-env/watchface-design/preview.html'
```

Use the bottom picker for faces/glances and **View** beside each glance for
details. The Pulse range buttons work; tapping a glance's lower content opens
its detail page. Readings and always-on controls preview availability states.

Edit `watchface-rework.template.html`, then refresh the self-contained fragment:

```sh
python3 still-watchface/design/refresh-preview.py
```

`watchface-rework.html` is generated from the template, SVG icon masters, existing
bitmap clock glyphs and the native runtime's plot fixtures. All examples are synthetic. It needs no
network, dependencies, phone or watch. The standalone wrapper at the path above
must also be regenerated using the visualization renderer after fragment edits.

The design restores the original forest palette, light central clock and
icon-led rows. A shared type scale uses 42 px primary values, 34 px secondary
statistics, 20 px titles/body/units and 18 px axes/captions in the drawing
coordinates. Analog dial numerals use 28 px. Dates use the common body style.
Number/caption centers are 44 px apart for primary metrics. The content uses
the same 0.93 scale about the center of the 466 × 466 display, preserving a
circular inset. The browser audit measures actual text and icon bounds, rather
than relying on a rectangular padding value. All nine digital faces/glances use
one clock size and center. Its actual PNG alpha bounds, rather than transparent
image cells, are centered at (233, 233). Health and Everyday no longer move the
clock upward/downward. The digital always-on faces use the same positioning.

Heart-rate units display as `BPM` to match the uppercase captions. Other units
retain their usual case (`ms`, `km/h`, `°C`). Primary quantities share one inline
number/unit layout, with 20 px units aligned to the number's visual center.
Outside uses this for wind speed, replacing its detached `km/h` caption; WIND
and RAIN use the same caption spacing as Vitals. Percent signs are preceded by
U+00A0, including battery percentages. Unit measurements include that space so
the numeric/icon group remains centered.

Original clock glyphs remain bitmap Inter; preview text uses one consistent
local sans-serif stack and regular weight. Native dashboard text uses the Zepp
system font; packaged bitmap faces use their generated glyph assets. Device
verification remains necessary for matching the actual native appearance.

Icons are Tabler Outline v3.55.0 SVG vectors from `shared/icons/`; they contain no bitmap images
and have no raster fallback. The viewer embeds their paths and shapes directly,
so all weather and metric icons remain vector at any zoom. Only clock glyphs
remain bitmap images. Icons use two roles: 32 px beside large values and 20 px
beside captions. Visible stroked bounds are fitted into these boxes without
changing aspect ratio. Every icon retains Tabler's 24 × 24 grid and 2-unit
stroke; glyphs are optically centered with translation only. The previous
custom per-icon scale adjustments are removed. The feels-like hand remains
yellow to match its plot. The source subset, version and MIT license are
recorded in `shared/icons/tabler-source.json` and `shared/icons/README.md`.

Icon-to-text spacing uses visible stroked bounds and actual text bearings,
rather than the transparent SVG boxes. `shared/icon-spacing.json` sets a gap
for each Tabler glyph and role: 5–7 px for readings and 3.5–4.5 px for captions
at the 466 × 466 design size. Adjacent icon/text pairs have at least 16 px
between them. Each complete row stays centered on its visible bounds. These
spacing rules currently apply to the design viewer.

The design viewer uses the existing yellow accent consistently for metric,
weather and status icons, the filled step-progress track, the selected pulse
range's text and underline, and the analog seconds hand. Readings and digital
time remain off-white; captions and structure retain the forest greens. Plot
keys keep their series color: green for rain and sleep duration, yellow for the
secondary feels-like temperature line. Always-on faces remain monochrome.
These color changes are a preview; the shared SVG masters and native exports
retain the previously packaged colors.

Native watch packages still use PNG compatibility exports generated from the
same SVG masters. This does not establish direct SVG support on the watch;
see `shared/icons/README.md` for the native renderer boundary.

Home and Essential show an identifiable battery icon/percentage instead of an
unlabelled bar. Step progress appears only in Activity, immediately below the
step count and goal. `3 OF 12 STAND HOURS` is the morning example: three hours
with standing detected toward a configured twelve-hour goal, as defined by the
[Zepp Stand API](https://docs.zepp.com/docs/reference/device-app-api/newAPI/sensor/Stand/).
It is a count of hours with standing behavior, not total time spent standing.
Fat-burning minutes remain in Activity details.

Local-only mode suppresses all phone-fed weather values and condition icons,
including the native cache on Home, Health and Everyday. Missing health data is
a separate state and does not suppress weather. Cached weather in the normal
example does not imply it is measured by the watch.

Restored plots: pulse (1 h / 6 h / day), hourly air/apparent temperature and
rain, nightly HRV, sleep stages, weekly sleep duration and HRV. Missing samples
remain gaps. Activity adds daily PAI, steps, standing, fat-burning minutes,
distance and calories. Vitals adds absolute skin temperature separately from
overnight skin-temperature deviation.

The revised layouts and sensor additions remain a design preview. Native
packages now include the Tabler icon exports and retain their existing layouts
and sensor wiring. PAI/activity wiring, native skin-temperature access and the
unfinished custom weather/overnight bridge still need implementation or device
verification.

All 24 SVG masters also rendered successfully in the isolated offline
watchface toolchain. The latest isolated Firefox check covered 76 view/state combinations, clock
centers measured independently from the original PNG alpha bounds, circular
edge clearance, text overlap, metric/caption gaps, icon roles, font sizes/weight,
absence of pixel images in every icon, 196 visible icon/text gaps and 204
optically centered rows, inline unit alignment, protected percent spacing, local-only weather, digital
always-on clock centers and the 320 px layout. The minimum measured content
clearance was about 18 px.
