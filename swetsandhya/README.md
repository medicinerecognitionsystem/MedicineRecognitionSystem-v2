# SwetSandhya

The phone app for the Medicine Recognition System. Point the camera at a
medicine package; the photo goes to the FastAPI backend, which returns what the
medicine is used for and who should avoid it.

There are two native apps with the same single screen:

| | Android | iOS |
|---|---|---|
| Directory | `android/` | `ios/` |
| Language and UI | Kotlin, Jetpack Compose | Swift, SwiftUI |
| Camera | CameraX | AVFoundation |
| Minimum version | Android 9 (API 28) | iOS 17 |
| Build with | JDK 17, Android SDK 36 | a Mac with Xcode 16+ |

The Django version (v0) has MedRec instead, in Java: the same app with another
name and icon.

## Running

Start the backend first, from the project root. It listens on every interface,
port 8000:

```bash
python main.py
```

| Where the app runs | Backend address |
|---|---|
| Android emulator | `http://10.0.2.2:8000` (Android default) |
| iOS simulator | `http://localhost:8000` (iOS default) |
| Physical phone | `http://<your computer's LAN IP>:8000`, on the same network |

### Android

Open `android/` in Android Studio, or:

```bash
cd android
./gradlew installDebug
./gradlew installDebug -PmrsBaseUrl=http://192.168.1.5:8000   # physical phone
```

Set `JAVA_HOME` to a JDK 17 (Gradle 8.14 does not run on 25), and `ANDROID_HOME` to the SDK.

A phone can also be pointed at your computer without rebuilding: tap the menu button (three lines) and
type the computer's IP address. Both must be on the same Wi-Fi, and the backend must accept
other devices. `python main.py` does; with `uvicorn main:app`, add `--host 0.0.0.0`.

Debug builds allow plain HTTP. **Release builds do not**, so give them an HTTPS
address with `-PmrsBaseUrl`.

### iOS

**The iPhone app has never been compiled or run**, because there was no Mac.

Open `ios/SwetSandhya.xcodeproj` and run. For a physical phone, choose your team
under Signing & Capabilities, and change the `MRS_BASE_URL` build setting of the
SwetSandhya target.

`Config/Info.plist` allows plain HTTP to local addresses. Remove that entry
before a real release.

## Tests

```bash
cd android && ./gradlew testDebugUnitTest

cd ios && xcodebuild test -project SwetSandhya.xcodeproj -scheme SwetSandhya \
  -destination 'platform=iOS Simulator,name=iPhone 16'
```

Both suites cover response parsing, the spoken sentences, the upload and its error messages, photo
format detection, the scan states, the photo checks, the quick read's names, the viewfinder geometry, and both crops. The camera
itself needs a real device and is not covered, so check on a phone that the crop shown
beside a result matches the brackets.

## Behaviour worth knowing

**Photos nothing can be read from stay on the phone.** Before sending, the app checks for
too little light, blur, and, with the phone's own text reader, no text at all. It then
says what to do, such as "Too dark. Add more light", with "Send anyway" beside it. The
light and blur limits let through all 249 packet photos labelled in `dataset/`. The
server can still read some photos that count as blurry (4 of 20 in a trial with
artificial blur), which is why sending is still offered. If the phone's reader takes more
than 1.5 seconds, the photo is sent. Glare is not checked.

**The phone reads the name first, the server confirms it.** While the photo is with the
server, ML Kit (Android) or Apple's Vision (iOS) reads it on the phone. A name found that
way is shown at once, marked "Not confirmed yet". What the medicine is for, its warnings
and the voice all wait for the server. If the server reads another name, that
one replaces it and the sheet says "Corrected". If the server fails, the unconfirmed name
is taken away again.

Turning the camera off during a scan, with calmer movement on screen, made the Android app
faster. On an OPPO A5 Pro, a budget phone, with saved photos and the server on a laptop over
a USB cable, medians of 8 scans:

| Seconds after the tap | Before | Now |
|---|---:|---:|
| Name read by the phone, "Not confirmed yet" | 4.8 | 2.9 |
| Answer from the server | 7.9 | 6.7 |

Over Wi-Fi the answer takes longer. No real packet was timed.

The quick read only accepts names spelled exactly as in `quick_names.txt`, a copy of the
server's list. After changing the list, run `python tools/export_quick_names.py`; a server
test fails if you forget. The photo is not sent to Google or Apple for this, but ML Kit
does send Google usage and device figures, which a privacy notice would have to mention.

**A camera photo is cropped to the brackets before it is sent**, with an 8% margin,
from a photo of about 8 megapixels or more. If no medicine is found in that part, the
app says "Taking a little longer" and sends the whole photo. Any other failure, such as
no connection, is reported at once. For a photo
from the gallery you choose the part yourself: a box opens around the whole photo, and its
corners, sides and middle can be dragged. Only that part is sent, with no second try
on the rest, because the rest may be another medicine.

**Photos are sent as they are when the backend accepts the format** (JPEG, PNG,
WebP, up to 10 MB) and converted to JPEG otherwise. iPhones shoot HEIC, which the
backend refuses. The uploaded file name is made from the photo's contents,
because the backend rejects a file whose extension and contents disagree.

**The server's address can be changed in the app.** The menu button (three lines) opens a
sheet from the bottom with one box. An empty box means the address built into the app, and
the port is 8000 unless one is typed, as in `192.168.1.5:8001`. The address is remembered,
and saving it says at once whether the server answers. Only the Android app has
this so far.

**The button right of the shutter is the light.** It is hidden if the camera has no flash,
as in the Android emulator's usual room scene; start the emulator with
`-camera-back emulated` to see it.

**The response is three parallel fields**, not a list of objects:

```json
{
  "genericName": "Ibuprofen, Aspirin",
  "purpose":     ["Pain reliever", "Fever reducer"],
  "do_not_use":  ["If allergic to NSAIDs", "Stomach ulcers"]
}
```

v2 adds a `medicines` list with how closely the name matched and
whether the label could be fetched: see [../docs/api.md](../docs/api.md).

`ScanResult` zips them into one entry per medicine. A short, missing or
wrongly-typed field gives a blank section rather than a failed scan.

**Every result is read aloud** with the phone's own text-to-speech, in English
because the labels are. The button beside the name stops it, or starts it again;
the next scan speaks again. It also stops when the result is closed or the app is
left. On Android the button is hidden if the phone has no English voice.

`SpokenResult` turns the label text into sentences: "The medicine you scanned is
Ibuprofen. It is commonly used as a pain reliever or fever reducer. However, do
not use it if ..." It adds joining words and leaves nothing out. openFDA runs a
label's separate points together, so it also puts back a break where a known point
starts. A point it does not know is read as it came.

## Design

SwetSandhya means "white twilight", and the colours say so: white surfaces that
warm to the orange of a low sun towards the bottom of the screen. The tokens are
defined once per app: `ui/Theme.kt` on
Android, `Theme/Palette.swift` and `Theme/Typography.swift` on iOS.

| Role | Value |
|---|---|
| Buttons and orange text | `#C24A00` |
| The shutter, icons and shapes, never text | `#F26A0F` |
| The no-camera view | `#8A3600` on `#FFF0E5` |
| The warning block | `#6B2A00` on `#FFE0C9` |
| Text, and quiet text | `#2B1B12`, `#705C51` |

Every text colour has a contrast of at least 4.5:1 on its background.

**Type.** The platform's own font. The medicine name is the one loud line (32,
bold); everything else is 14 to 22, told apart by weight before size.

**The interface says it, not a sentence.** The viewfinder is live
while you aim and behind a result. The camera and its light are off during a scan, which
makes the phone faster, and the photo stands in their place. Brackets show where to aim;
they turn orange and breathe while scanning. The photo taken sits beside the name, so you can check it is the
box in your hand. The purpose is a quiet line under the name, and the warning is
the only block. With several medicines, only the first gets the large name.

**The camera view is edge to edge with square corners**, like the phone's own
camera. The brackets are rounded, and one rounded shape inside another looked bad.

Nothing looks like a button unless it is one. Keep messages to a few words.

Still no home screen, and no scan line pulling the eye off the label.

Each app uses its platform's own parts. Android is Material 3 with Roboto and a
modal bottom sheet. iOS uses SF Pro with rounded headings that follow Dynamic
Type, SF Symbols, and a system sheet with detents.

Keep the two apps in step. A change to a message, a state or a layout rule in
one belongs in the other. The one difference on purpose is the address sheet, which only
Android has so far.
