# SwetSandhya

The phone app of the Medicine Recognition System v2. Point the camera at a medicine packet, and the app
sends the photo to the FastAPI server. The server answers with what the medicine is for and who should avoid it.

There are two native apps with the same single screen:

| | Android | iOS |
|---|---|---|
| Directory | `android/` | `ios/` |
| Language and UI | Kotlin, Jetpack Compose | Swift, SwiftUI |
| Camera | CameraX | AVFoundation |
| Minimum version | Android 9 (API 28) | iOS 17 |
| Build with | JDK 17, Android SDK 36 | a Mac with Xcode 16+ |

v0 and v1 use an older Android app, MedRec, written in Java.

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

**The iPhone app has not been tried on an iPhone yet.** GitHub's Mac compiles it and runs its tests in a simulator,
which has no camera.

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

**Bad photos are caught before sending.** The app checks for too little light, blur, and no text at all, using the phone's
own text reader. It then says what to do, such as "Too dark. Add more light", with "Send anyway" beside it, because the
server can still read some blurry photos (4 of 20 in a trial with artificial blur). All 249 packet photos labelled in
`dataset/` pass the light and blur checks. If the phone's reader takes more than 1.5 seconds, the photo is sent. Glare is not
checked.

**The phone reads the name first, and the server confirms it.** While the server works, ML Kit (Android) or Apple's
Vision (iOS) reads the photo on the phone. A name found that way is shown at once, marked "Not confirmed yet". The purpose,
the warnings and the voice wait for the server. If the server reads another name, that one replaces it and the sheet says
"Corrected". If the server fails, the unconfirmed name is removed.

The camera is off during a scan, because leaving it on slowed the Android app down. These are medians of 8 scans on an OPPO
A5 Pro, a budget phone, with saved photos and the server on a laptop over a USB cable:

| Seconds after the tap | Camera left on | Camera off, slower animation (now) |
|---|---:|---:|
| Name read by the phone, "Not confirmed yet" | 4.8 | 2.9 |
| Answer from the server | 7.9 | 6.7 |

Over Wi-Fi the answer takes longer. We have not timed a real packet.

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
whether there is a description: see [../docs/api.md](../docs/api.md).

`ScanResult` zips them into one entry per medicine. A short, missing or
wrongly-typed field gives a blank section rather than a failed scan.

**Every result is read aloud** in English, with the phone's own text-to-speech. The button beside the name stops it or
starts it again. It also stops when the result is closed or the app is left. The button is hidden on an Android phone
without an English voice.

`SpokenResult` turns the label text into sentences: "The medicine you scanned is Ibuprofen. It is commonly used as a pain
reliever or fever reducer. However, do not use it if ..." It leaves nothing out. openFDA runs the points of a label
together, so it also puts a break before each point it knows.

## Design

SwetSandhya means "white twilight". The screens are white and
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

**Type.** The platform's own font. The medicine name is large and bold (32); everything else is 14 to 22.

**The screen.** The live camera picture is there while you aim and behind a result. During a scan the photo takes its
place. Brackets show where to aim, and they turn orange and move while scanning. The photo is shown beside the name, so you
can check that it is the right packet. The purpose is in small text under the name, and the warning is the only coloured
block. With several medicines, only the first gets the large name.

**The camera view** fills the screen and has square corners, like the phone's own camera. Only the brackets are rounded.

Only buttons look like buttons, and messages are a few words long. There is no home screen and no moving scan line.

Each app uses its platform's own parts. Android is Material 3 with Roboto and a
modal bottom sheet. iOS uses SF Pro with rounded headings that follow Dynamic
Type, SF Symbols, and a system sheet with detents.

If you change a message or a layout in one app, change it in the other too. Only the address sheet differs, because the
iPhone app does not have it yet.
