
# AnotherGlass for Google Glass

![Logo](mobile/src/main/ic_launcher-playstore.png "Logo")

Companion application to handle **Google Glass Explorer Edition** and **Google Glass Enterprise Edition** communication with a phone without the official "My Glass" application and related Google Services.

This is a fork of [inckie/AnotherGlass](https://github.com/inckie/AnotherGlass) that adds navigation, voice commands, calls and texts, the phone's assistant, translation with the camera, an agenda and a timer for the Explorer Edition.

| Feature | Explorer Edition | Enterprise Edition |
| --- | --- | --- |
| Notifications | Yes | Yes |
| Photos and full messages in notifications | Yes | No |
| Clear notifications on the phone from Glass, and reply to them | Yes | No |
| Music controls | Yes | Yes |
| Phone GPS on Glass, map of where you are | Yes | Yes |
| Google Maps directions, with a moving map | Yes | No |
| Voice commands for the phone | Yes | No |
| Call and text your contacts by voice | Yes | No |
| Talk to the phone's assistant (Gemini) | Yes | No |
| Translate signs and menus with the camera | Yes | No |
| Agenda from the calendar of the phone | Yes | No |
| Timer | Yes | No |
| Send a Wi-Fi network from the phone to Glass | Yes | No |
| Tilt to wake up (be aware of battery usage) | Built into Glass | Yes |

The additions of this fork were tested with a Glass Explorer Edition and a Pixel 10.

## Install

For the Explorer Edition, without building anything. You need:

* Glass Explorer Edition, best with its last system update (XE22 or newer), which works without a Google account
* A phone with Android 7 or newer, and Android 13 or newer to recognize voice commands
* A computer with the [Android platform tools](https://developer.android.com/tools/releases/platform-tools), and a USB cable for Glass

**On the phone**

1. Open the [latest release](https://github.com/rhodejo/AnotherGlassRedux/releases/latest) and download the `AnotherGlass-phone` file.
2. Open it, and allow the browser to install applications if Android asks.

**On Glass**

1. On Glass, open Settings, then Device info, and choose "Turn on debug".
2. Connect Glass to the computer, and tap Glass to allow the connection. `adb devices` should list it as `device`. If it isn't there on Windows, install the [Google USB driver](https://developer.android.com/studio/run/win-usb).
3. Download the `AnotherGlass-glass-explorer` file to the computer, and install it from the same folder:

```
adb install -r AnotherGlass-glass-explorer-1.2.apk
```

**Connect them**

1. Pair Glass in the Bluetooth settings of the phone.
2. Open AnotherGlass on the phone, and turn on the switch at the top.
3. On Glass, tap the clock, swipe to `Connect to phone`, tap it, and choose `Bluetooth`.

Then turn on what you want to use in the phone application, Android asks for the permissions. See [Running](#running) for the settings and other ways to connect.

New versions install over the old one the same way, and keep the settings. Update the phone and Glass together, new features need both. Turn on the switch in the phone application again afterwards.

## Building

The project consists of these modules:
* **glass-xe** - Google Glass Explorer Edition application, containing Client Service
* **glass-ee** - Google Glass Enterprise Edition application, containing Client Service
* **mobile** - companion application for mobile device, containing Host Service
* **shared** - a shared module with shared classes and constants
* **glass-shared** - a shared module between Glass applications
* **xray-core**, **xray-android**, **xray-ui** - logging, and the log screen of the phone application

The project uses a submodule, get it first:

```
git submodule update --init
```

Open and build in Android Studio, or use the command line:

```
./gradlew :mobile:assembleDebug :glass-xe:assembleDebug
adb -s <phone> install -r mobile/build/outputs/apk/debug/mobile-debug.apk
adb -s <glass> install -r glass-xe/build/outputs/apk/debug/glass-xe-debug.apk
```

`adb devices` lists the serial numbers of the phone and of Glass. The phone needs Android 7 or newer, and Android 13 or newer to recognize voice commands.

Builds can be signed by adding following properties in the root `local.properties` file:

```
keystore_path=<path to key store>
keystore_password=<keystore password>
key_alias=<key alias>
key_password=<key password>
```

## Running

### Google Glass Explorer Edition

Supports both Bluetooth and Wi-Fi connection modes. Use Bluetooth if you can: the Wi-Fi connection is not encrypted, and talking to the assistant always goes over Bluetooth.

1. Pair Glass with the phone, and install both applications.
2. In the phone application, choose Bluetooth or Wi-Fi, and turn on the switch at the top.
3. On Glass, tap the clock and choose `Connect to phone`. Then choose the connection:
   - `Bluetooth` to connect to the paired phone. It turns Bluetooth on if it is off.
   - `Wi-Fi` to connect using the current network gateway IP, for example to the hotspot of the phone.
   - `Scan QR code` to scan the server IP from a QR code (`ip` or `ip|label` format), if both are on the same network. The phone application shows it in Wi-Fi mode. The last scanned IP becomes a quick option.

Glass keeps trying for about 30 seconds, or longer if the phone is out of range. Tap the card of AnotherGlass on Glass and choose `Disconnect` to stop.

#### Phone settings

| Setting | What it is for |
| --- | --- |
| `Location and map` | Phone location and maps on Glass. Allow location "all the time" |
| `Notifications` | Notifications, music and directions. Needs notification access |
| `Calendar` | The agenda. Needs access to the calendar |
| `Open apps by voice` | Lets voice commands open Maps and YouTube Music. Needs "display over other apps" |
| `Assistant answers` | Answers of Gemini as text. Needs the accessibility service of AnotherGlass |
| `Calls by voice` | Needs access to contacts and calls |
| `Texts by voice` | Needs access to contacts and SMS |
| `Play songs by name` | Finds songs for voice commands. Needs a YouTube API key |
| `Translate with the camera` | The languages, and which ones to keep on the phone |
| `Notification filters` | Which notifications go to Glass |
| `Connect Glass to Wi-Fi` | Sends a network name and password to Glass, which only supports 2.4 GHz |
| `Show QR code` | The address of the phone, for a connection over Wi-Fi |

The switches can be changed before Glass is connected. The menu in the corner has a test notification and the logs.

If Android calls a setting restricted, open the App info of AnotherGlass, and choose "Allow restricted settings" in its menu.

### Google Glass Enterprise Edition

Uses Wi-Fi to connect to the phone, and has none of the additions of this fork. Bluetooth is not supported (it has issues connecting from UI on latest firmware, and can only be connected from hidden Applications settings on my device, but disconnects often).

1. Setup and start Wi-Fi hotspot on the phone.
2. Connect the Glass to the phone's Wi-Fi hotspot.
3. Install both applications.
4. Select Wi-Fi connection mode in the mobile application.
5. Turn on the switch at the top of the phone application. Accept the permissions requests.
6. Run AnotherGlass application the Glass device from the launcher. Accept the permission requests.

Connection service keeps running in the background even if application is closed. Use swipe up or two fingers swipe down gestures to stop the service when in the application.

Without using a hotspot, if both devices are on the same Wi-Fi network, you can generate a QR code with the phone local IP address and scan it on the Glass by long-pressing the Service state card and selecting `Barcode` option.

To enable GPS location passthrough on the Glass you will need to give the application `MOCK_LOCATION` permission. Run ADB command `adb shell appops set com.damn.anotherglass.glass.ee android:mock_location allow`, or tap on the Map card to open Developer settings and set AnotherGlass as GPS mocking application. Restart the service after the change.

## Navigation (Explorer Edition)

Start a route in Google Maps on the phone, or by voice from Glass. A card shows the next turn, the road and the arrival time while the route lasts.

With `Location and map` on, the card also shows a map that follows the phone, with the direction of travel up. It has no line for the route: Google Maps only shares its directions, in its notification. An update of Google Maps can change that notification, and break the card.

Maps are drawn on the phone from [OpenStreetMap](https://www.openstreetmap.org/copyright) and sent to Glass, so Glass needs no internet for them. The map servers can tell roughly where you are. Turn off `Location and map` to stop that, directions still work as text.

## Voice commands (Explorer Edition)

Glass only recognizes a fixed list of phrases after "ok glass", so the names of these commands come from that list. `Connect to phone`, `Call or text someone` and `Show my calendar` are not on it: tap the clock, swipe to them and tap.

Say "ok glass, make a request", and then:

| Say | What happens |
| --- | --- |
| "navigate to *(place)*", "take me to *(place)*" | Starts a route in Google Maps |
| "play *(song or artist)*" | Finds it with the YouTube API and plays it in YouTube Music |
| "play music", "pause", "next", "previous" | Controls the music |
| "call *(name)*", "call *(name)* at work" | Calls a contact, see below |
| "text *(name)* *(message)*" | Sends an SMS to a contact, see below |
| "talk to assistant", "ask Gemini" | Opens the assistant, see below |
| "set a timer for *(time)*", "cancel the timer" | Starts or stops the timer of Glass |
| "what's on my calendar", "what's next" | Shows the agenda |

Anything else is taken as a place to navigate to. Tap when you have finished speaking, swipe down to cancel.

* Speech is sent over Bluetooth and recognized on the phone, so Glass needs no Wi-Fi. If the phone can't do that, Glass uses its own recognizer, which needs Wi-Fi.
* Commands also work while the phone is locked. Google Maps only starts a route once the phone is unlocked.
* Playing a song by its name needs a free API key of your own: create one in Google Cloud with YouTube Data API v3 enabled, then add it under `Play songs by name` in the phone application. It is stored only on that phone, and is not a part of the build.

## Calls, texts and replies (Explorer Edition)

The contacts of Glass itself came from servers that Google has closed. These use the contacts of the phone instead. Turn on `Calls by voice` and `Texts by voice` in the phone application first.

* **Call:** say "ok glass, make a request", then "call" and a name. Glass shows who it is going to call, swipe down within 3 seconds to stop it. The sound is on Glass if it is worn, and paired with the phone as a headset. Otherwise it is on the phone.
* **Text:** say "make a request", then for example "text Mom I'm running late". Glass shows the message, tap to send it or swipe forward to say it again. Without a message, Glass asks for it.
* **Reply:** open a notification and tap it, then say your answer. This works with every application that takes a reply in its notification, and the reply goes out through that application. It needs none of the two settings.

* **Starred contacts:** tap the clock and choose `Call or text someone`, or say "make a request", then "show my contacts". Swipe to somebody, tap, and choose between a call and a text. "Call" or "text" without a name shows them too. These are the contacts with a star on the phone, up to 20.

If several contacts fit, swipe to the right one and tap. The contacts stay on the phone, Glass only gets the names that fit, and the number it calls. Texts are sent as SMS and not as RCS, and your carrier can charge for them. Emergency calls only work on the phone itself.

If Android doesn't allow the permissions, open the App info of AnotherGlass, and choose "Allow restricted settings" in its menu.

## Assistant (Explorer Edition)

Say "ok glass, post a question", wait for "Go ahead, ask", and ask. Glass acts as a Bluetooth headset of the phone, so the assistant listens and speaks through it. Glass has to be paired with the phone and worn: it doesn't carry the sound otherwise. This works without the connection of AnotherGlass, everything below needs it.

Turn on `Assistant answers` in the phone application to see the answers of Gemini as text:

* Swipe to scroll, tap to reply, swipe down to close.
* If the answer ends with a question, Glass listens again on its own, up to 5 times in a row.

Gemini has no way to share its answers, so an accessibility service reads them from its window. It only looks at the Gemini window, only during a conversation started from Glass, and sends the text only to Glass. An update of Gemini can break this.

If Glass shows "Reconnecting to your phone…", the Bluetooth link didn't let the sound through, and Glass is restarting its Bluetooth. Ask again when it is done.

Glass takes every refusal of the phone for a failed phone call, and leaves an "Unknown" call in the timeline that applications can't remove. The application avoids causing them, but if the phone is busy at that moment, there can still be one. Delete it by hand.

## Translation with the camera (Explorer Edition)

Say "ok glass, translate this", and look at a sign or a menu. Glass shows what its camera sees, with the translation over the original text.

| Do | What happens |
| --- | --- |
| Swipe | Zooms in and out |
| Tap | Holds the picture, to look at it calmly. Tap again to go on |
| Swipe while the picture is held | Shows the texts one by one in large letters |
| Swipe down | Goes back |

The phone finds out the language and translates to its own one. Over Bluetooth, a new translation takes one to three seconds, and it stays on its text meanwhile if you move your head. Choose others under `Translate with the camera` in the phone application.

* It reads languages with Latin letters, Chinese, Japanese, Korean, Hindi and Marathi. It can't read others, such as Russian, Greek, Arabic or Thai, but it can translate to them.
* A language takes about 30 MB. The phone downloads it the first time it is needed, only over Wi-Fi without a data limit. Download it in the application before a trip, then it works without internet.
* It uses [ML Kit](https://developers.google.com/ml-kit) of Google, and needs Google Play services. Pictures and texts are translated on the phone, and are not stored or sent anywhere else. ML Kit reports to Google how it is used and how well it works, [without the pictures and texts](https://developers.google.com/ml-kit/android-data-disclosure).
* Notifications and music wait in the timeline meanwhile, only directions and timers still come up.
* The camera takes a lot of power. The screen closes after 3 minutes without anything new.

Translations by Google.

## Timer (Explorer Edition)

Say "ok glass, start a timer", swipe to choose how long, and tap to start. Or ask the phone for any time, for example "set a timer for an hour and a half".

The timer runs on Glass and doesn't need the phone. Tap its card to pause it, add a minute or cancel it. When the time is up, Glass turns its screen on and beeps for up to a minute, tap to stop. There is one timer at a time, and it is lost if Glass restarts.

## Agenda (Explorer Edition)

Say "ok glass, make a request", then "what's on my calendar". Or tap the clock and choose `Show my calendar`. It shows the next 7 days, one card for every event, swipe to see more.

The events come from the calendars that are visible on the phone, without those you have declined. The phone reads them each time and sends them only to Glass, which doesn't save them. Turn on `Calendar` first.

## Notifications

Notifications of the phone appear in the timeline of Glass. On the Explorer Edition they come with photos, tap one to read all of it and swipe to scroll. A swipe down then closes it, and clears it on the phone too. A tap replies if the application allows it, and closes it otherwise.

## Details

Originally, Glass application was serving as a host, and mobile was supposed to connect to it when some updates needed to be passed over, like notification status change or URL intent. But it turned out that the primary use case for the service was to serve as a GPS location provider, since most of my glassware is relying directly on web backends through tethered connection, so I switched the roles. In the future, I can add some 'temporary disconnected' state, when the Glass side will disconnect from the mobile application, but will open listening port so mobile application can 'knock' to re-instantiate the connection.

Data is sent as JSON Lines. If a message has a number as `attachment`, that many bytes follow after its line, which is faster for pictures. Java object stream is supported too, see `SerializerProvider`.

## Media Playback Controls

While the Host Service is running, AnotherGlass mirrors the currently playing media session from the phone to Glass in near real-time. Any app that integrates with the Android media system (Spotify, YouTube, YouTube Music, Podcast apps, etc.) is supported automatically. The phone application only needs notification access, turn on `Notifications` to grant it.

**What you see:**
- The current track title, artist, and playback state are shown on the phone app UI.
- **Explorer Edition:** a dedicated media live card appears in the Glass timeline whenever something is playing. Tap it to open the playback controls screen.
- **Enterprise Edition:** a media card appears in the Glass timeline when a session is active.

**Controls from Glass:**
- **Tap** — play / pause toggle.
- **Double-tap** — skip to next track.
- **Explorer Edition playback screen:** swipe left/right to reach dedicated Previous and Next track cards; tap either to send that command.

In the phone application, controls that the source app does not support are disabled. Glass always offers all of them.

The media card disappears automatically when there is nothing playing.

## Checking the Glass screens
Debug builds of the Explorer Edition application can show its cards with made-up content, without a phone:

```
adb -s <glass> shell am startservice -n com.damn.anotherglass.host/com.damn.anotherglass.glass.host.ScreenProbeService --es screen media
```

Use `--es screen stop` to remove them. The other names are in `ScreenProbeService`.

## Debug Python client
There is a simple Python client in `python` folder to test the Glass Enterprise application without the mobile application. It can send fake GPS coordinates, notifications, and simulated media playback state to the Glass, and also receives and handles media control commands sent back from the Glass.
It uses JSON Lines, the default communication protocol (`SerializerProvider.currentSerializer`).

## APK Server
There is a small GUI tool in `python/apk_server.py` to simplify sideloading APK files onto the Glass over Wi-Fi without ADB.

1. Run `apk_server.py` (requires `qrcode` and `Pillow` from `python/requirements.txt`).
2. The tool scans its own directory for `.apk` files and lists them.
3. Select the APK you want to install and press **Start** — a local HTTP server starts serving that file.
4. A QR code with the download URL is displayed. Scan it on the Glass using the `Scan QR code` connection option (or any QR scanner), then open the URL in a browser or download manager to install the APK.
5. Press **Stop** or close the window when done.

## AnotherGlass Plans

These are the plans of the original project, without what is done already.

### General

* Rewrite the connections loops, so listening thread will be waiting for the incoming messages, and sending will happen in a separate thread (how I have peek/sleep cycle typical for desktop applications).
* Enable/disable GPS dynamically (not sure if we can track it on the Glass though, but I can add a toggle intent/proxy service binding for use in my GlassWare at least).
* Bi-directional intent routing (navigation, sharing). Actually, done in separate repo due to tight integration with private GlassWare.
* Add file logging on both the Glass applications for debugging.
* Map Card zoom levels selector.

### Glass Enterprise Edition

* Improve initial connect experience on the Glass Enterprise Edition:
   * handle permissions and MockGPS status changes without restarting the service.
* Add option to run service without mobile application connection to simulate Explorer Edition features:
    * Add useful Voice Commands
    * Implement WidgetHost to simulate Explorer Edition Timeline LiveCards
    * Add Notifications "Tail" to simulate Explorer Edition
    * Probably replace Launcher (need to add shortcut to Glass Settings then)
* Add Bluetooth connection mode.

### Glass Explorer Edition
* Make a better Service Dashboard LiveCard.
* Try to handle notifications action buttons on the Glass.
* Handle Bluetooth reconnects (Glass sometimes loses the Bluetooth connection and immediately reconnects, but I stop the service for now).

## GlassWare Plans

I plan to write a number of small GlassWare applications to provide contextual AR information.

These applications will work with their own back-ends, and in some cases, have companion applications on the mobile to offload heavy calculations, or access some specific device data.
Also they will make use of AnotherGlass to handle initial setup and route intents.

* Face capture/recognizer (written, but not public)
* Better navigation directions (written, but not public)
* Voice recorder
* Better QR2 scanner

## License

MIT, see [LICENSE](LICENSE).
