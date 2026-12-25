# Aluminium design lab

Open Player preview, then long-press the PodBahn name, in landscape. The rest of the app now shares its finish through `Aluminium.kt`; the lab remains the place to try interactions. This isolated experiment uses seven original synthetic sleeves and two example track slots each. Its timer is silent and independent of the iAP simulator. Demo returns to the existing player.

| Study | Interaction to evaluate | Tradeoff |
|---|---|---|
| Sleeves | Swipe to snap, tap a side sleeve to centre it, tap the centre to open Index | Strong recognition by artwork, slow over long distances |
| Deck | Tap artwork for album tracks, try play/pause or skip | Large playback targets, no library context |
| Index | Tap an album on the left and a track on the right | Fast precise selection, more text |

The top selector switches studies. Choosing another album resets the lab timer. No seeking or real device control. Target 1024 × 600 landscape. Portrait is covered separately by the existing player tests.

Reused AndroidX Foundation HorizontalPager for dragging, snapping and page offsets (https://developer.android.com/develop/ui/compose/layouts/pager), existing Compose Material and PodBahn transport glyphs. Original Canvas artwork generated in memory. No new dependencies or third-party assets.

CI captures sleeves.png, index.png and deck.png in each emulator artifact. Compare Android 14 at 1024 × 600, with Android 8 as a compatibility check.
