# Aura screens

HTML designs for the Android redesign. They load the app's own shader and fonts from
`android/app/src/main`, so the browser and the phone render from the same files.

Serve the repository root and open the page:

    python3 -m http.server 8377 --bind 127.0.0.1
    http://127.0.0.1:8377/design/aura/index.html

`?s=today` shows one screen. `&t=6` freezes the gradients at second 6 for a repeatable screenshot.

`presets.js` holds the card colours. They were fitted by a random search that compares the shader's
output with the cards in the reference images. `Aura.kt` carries the same numbers.
