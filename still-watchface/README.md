# still. face — 0.1.0 (source only)

Original 466 × 466 round watchface for Amazfit Active 2. Black AMOLED background; geometric sage/neutral glyphs, 24/12-hour clock via the native time widget, month-day, step counter and battery. Native OS widgets, no JS timer, background service, GPS, health API polling, network permission or extra sensors. Normal mode includes date/counters; AOD contains only white thin hour/minute glyphs and the AM/PM indicator in 12-hour mode. Device firmware controls AOD scheduling, burn-in mitigation, data availability, and display behavior. No battery-life claim.

## Build and validate

1. Install Node.js and the official Zeus CLI (`npm install -g @zeppos/zeus-cli`). Use a current Zepp OS simulator that supports the target; note its version. See <https://docs.zepp.com/docs/guides/tools/cli/>. This environment has Node but not Zeus or the simulator.
2. Replace the **placeholder** `app.appId` in `app.json` with your own assigned, unique Zepp developer watchface ID. Do not install the placeholder blindly, since it could collide with another installed watchface. Keep it stable after first installation. The eight `deviceSource` entries come from the official [round Active 2 device list](https://docs.zepp.com/docs/reference/related-resources/device-list/); the Square version is deliberately excluded. Verify actual model/firmware and API support (target/minimum 4.2.0) before installing.
3. Run `node tools/check_face.js` (mock widgets only). The original PNG assets are included; regeneration is optional: `python -m pip install Pillow`, then `python tools/generate_assets.py`. No font files are needed or included. The source previews are rendered from the same asset PNGs, not screenshots from the simulator; sample digits are illustrative.
4. From this folder, run `zeus dev`, select the Active 2 round simulator and verify normal/AOD layout. Run `zeus build`; the official CLI should output a `.zab` in `dist/`. If the CLI template uses a different watchface entry registration or asset layout, use `zeus create` to generate a watchface template for this device, copy the assets and adapt the registration wrapper/module path to that template. The source uses the documented `hmUI` widget properties but the `WatchFace` source wrapper, widget positioning/AM-PM behavior, and Zeus packaging have not been verified by the real CLI.
5. The supplied Gadgetbridge `ZeppOsFwHelper.java` reads ZAB/ZPK packages and chooses a compatible `deviceSource`. With a successfully built and simulator-tested file, open still. > Device > Watch > Install local file. Select the actual `.zab`, review the existing installer's detected type and compatibility. If it is not recognized specifically as a compatible watchface, stop. Do not rename a source ZIP to ZAB or bypass the compatibility checks. Keep your original watchface available for recovery.
6. Compare normal 12/24-hour settings, 00:00 and 23:59, midnight date rollover, battery 0/100%, steps 0/99999, missing counter data, AOD after several minutes, transitions, and 48–72-hour battery use under identical conditions with a stock watchface. Check whether the platform displays missing data correctly; heart rate was intentionally omitted from this first face rather than imply an unverified live sensor value. Test Standard and Premium firmware separately. No installation or hardware test has run yet.

## Source references

- <https://docs.zepp.com/docs/watchface/app-json/> — config v3, platform declarations
- <https://docs.zepp.com/docs/watchface/api/hmUI/widget/IMG_TIME/> — native digit time
- <https://docs.zepp.com/docs/watchface/api/hmUI/widget/IMG_DATE/> — date
- <https://docs.zepp.com/docs/watchface/api/hmUI/widget/TEXT_IMG/> — counters
- <https://docs.zepp.com/docs/watchface/api/hmUI/widget/data_type/> — step/battery data
- <https://docs.zepp.com/docs/watchface/api/hmUI/createWidget/> — display levels (`ONAL_AOD` is the documented spelling)
- <https://docs.zepp.com/docs/watchface/specification/> — AOD lit pixels below 10%, white on black, no seconds.

The generator counts transparent-edge glyph pixels conservatively, assuming the four largest digits plus colon and both AM/PM indicators. The 4.42% bound is for generated assets on a round 466-pixel display, not an actual firmware screen measurement or battery test.

The original watchface JS, assets and generator are AGPL-3.0-or-later, like the surrounding still. fork. The upstream Zepp documentation is linked, not bundled. See the included LICENSE.
