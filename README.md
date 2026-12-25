# Bearing

Two Android phones that point to each other. It works like a compass, except that it points to a person, with the distance.

**[Download the latest APK](https://github.com/AB0x/bearing/releases/download/latest/Bearing.apk)** (Android 10 or later). Install it on both phones.

## Using it

1. While you are together, one person taps **Add someone** and shows the code. The other scans or types it. This works with no network.
2. Open each other's names. If you are about to split up, tap **We're side by side** first.
3. Later, open each other's names again. Hold the phone at your chest, turn once in a full circle, then follow the beam.

The dial's top is where your phone points. A wide blue pool means not sure yet; a narrow yellow beam means that way. A second, hollow arrow means two directions fit, and a few steps will settle it.

**Practise alone** on the first screen hides a pretend person nearby, so you can learn how it behaves with your real steps.

## Two modes

| | No network | Online |
|---|---|---|
| Needs | Bluetooth, Wi-Fi switched on, location switched on | The same, plus mobile data or Wi-Fi |
| Finds them by | Bluetooth strength, long-range Bluetooth, Wi-Fi timing, ultra-wideband, silent 17 to 20 kHz chirps, step counting, compass, barometer, satellites | All of that, plus positions sent through a relay server |
| Reach | Tens of metres in a crowd, more in the open | Any distance |

Satellites work without a SIM, so the first mode uses them when there is sky. That can be switched off. When data is jammed but texts still pass, **Text my position** sends a fix by SMS or any messenger, and the other person shares that text to Bearing.

## The maths

A phone can measure how far away another phone is, but a distance has no direction in it. `core/Finder.kt` keeps 3000 guesses. Each holds a position, how fast radio fades here, how much a body blocks it, and how far apart the two compasses are. Every signal makes some guesses more believable, and every step or turn changes what the guesses predict, so wrong ones die out.

| Source | What it gives | Used as |
|---|---|---|
| Bluetooth strength | Rough distance, and direction from the shadow of the body holding the phone | Skewed error, because crowds only weaken a signal |
| Wi-Fi round trip (802.11mc over Wi-Fi Aware) | Distance to 1 or 2 m | Skewed error, because reflections only lengthen a path |
| Ultra-wideband | Distance to about 20 cm, plus angle | On phones that have it |
| Sound | Distance to centimetres within about 10 to 30 m | Up and down chirps, so clocks, audio delay and walking speed cancel |
| Steps, gyroscope, compass | Both paths | Sent as running totals, so one packet repairs any gap |
| Satellite positions | East and north offset | Combined accuracy of both phones |
| Raw satellite distances | Offset with shared errors removed | Differenced between phones and satellites, no internet needed |
| Barometer | Height difference | After standing side by side |

Simulated results from the test suite, with radio made worse than the filter assumes (150 trials each). Real crowds will differ.

| Situation, partner 35 to 40 m away | Median direction error |
|---|---|
| One slow turn on the spot, Bluetooth only | about 20° |
| 12 steps, a corner, 12 steps, with Wi-Fi timing | about 6° |
| Started together, then 100 steps each with no radio at all | about 3° |

Following the arrow with Bluetooth alone reached the other person in about 9 of 10 trials.

## Limits

- An app cannot raise the power of the Wi-Fi or Bluetooth radio. Long-range Bluetooth is used where the phone has it.
- Steel, concrete and speakers bend a compass. The app says when the field looks wrong.
- Both people must have the app open on each other's name. Hold the phones up for the best step tracking; a pocket makes it rougher.
- Satellite, ultra-wideband, Wi-Fi timing and sound links need two real phones to test. Automated tests cover the maths, and the Bluetooth and internet links on emulators.
- Do not rely on it in an emergency.

## Privacy

A phone can be found only while its search is running, only by the person whose name is open, with a notification showing. It stops after 6 hours. Messages use AES with keys grown from the shared code (PBKDF2), and Bluetooth packets carry no fixed identity. With **Pass on other people's signals** on, phones repeat each other's locked packets without being able to read them.

Online mode sends locked messages through two free public MQTT relays, broker.hivemq.com and broker.emqx.io, which promise no uptime. They can see that two addresses are talking, but not what is said. You can set your own server in Settings. Positions sent as text are ordinary text.

## Layout

- `core/` pure Kotlin maths, packets and encryption, covered by `CoreTest`
- `device/` radios, sensors, satellites, sound, the engine that joins them
- `ui/` screens

Every push to `main` is tested, opened screen by screen on an emulator, tried between two emulated phones, and released. Put `[check]` in the commit message to skip the release. `ci/kt.sh` compiles and runs the core without an Android SDK. Overpass typeface: SIL Open Font License 1.1.
