# Tabler Outline icon masters

These 24 SVG roles use 22 selected icons from **Tabler Icons v3.55.0**, pinned
to commit `61253b1946364dd4bb187b423eb43ff5b52ed8fd` in the
[official repository](https://github.com/tabler/tabler-icons/tree/v3.55.0).
They contain paths and geometric shapes, with no embedded pixel images,
external resources, icon fonts or runtime downloads. No icon package is installed.

`upstream/tabler-outline/` retains the exact downloaded SVGs and MIT license.
`tabler-source.json` records each role's source URL, upstream SHA-256, adapted
SHA-256, release and commit. Adaptations set the green/yellow colors, remove
invisible canvas paths and CSS classes, and translate visible ink to the center.
Visible paths, the 24 × 24 grid and the 2-unit stroke are preserved.

Examples: `steps.svg` uses `shoe`; `thermometer.svg` uses `temperature`;
`hand.svg` uses `hand-stop`; `pulse.svg` uses `activity-heartbeat`.
The generic weather, partly-cloudy and cloudy roles share Tabler's stock `cloud`
symbol; this release has no `cloud-sun` icon. Rain, snow, fog, storm, clear and
unavailable weather use `cloud-rain`, `cloud-snow`, `mist`, `cloud-storm`, `sun`
and `cloud-off`, respectively. All icons come from the same outline family.

The design viewer embeds and draws the vectors directly. `viewBox` preserves
the original design coordinates. `data-ink-box` records the translated visible
stroked bounds; there is no per-icon rescaling. Refresh the viewer offline:

```sh
python3 still-watchface/design/refresh-preview.py
```

Regenerate all existing native icon exports, preserving their pixel dimensions,
with the SVG renderer already pinned in the isolated watchface toolchain:

```sh
bash tools/watchface/run exec node scripts/export-icons.cjs
```

This verifies the original source checksums and generates 46 PNG compatibility
exports. It also copies the exact MIT license into the assets of all six watch
projects so the attribution is retained in built packages.

The native asset generators read these same masters through
`scripts/icons.py`. Their PNG files are compatibility outputs for the existing
Zepp `IMG` widgets, not the editable sources. Current watch packages still
render those PNGs. Direct SVG loading is not documented by the
[Zepp IMG API](https://docs.zepp.com/docs/reference/device-app-api/newAPI/ui/widget/IMG/).
Using vector primitives on the watch would require a separate
[Canvas renderer](https://docs.zepp.com/docs/reference/device-app-api/newAPI/ui/widget/CANVAS/)
and device verification; SVG support has not been established on the Active 2.

SVGs and preview generation need only Python's standard library. The isolated
export command uses its existing Sharp dependency and needs no fonts or network.
The full Python face generator retains its Pillow/CairoSVG and Inter font
requirements. No new build dependency was introduced.
