# Velum

🇩🇪 [Deutsche Version](README.de.md)

![Velum – start page with a memory from three years ago](screenshots/01-start.jpg)

**Velum** (Latin for "canvas") shows the photos from your own [Immich](https://immich.app) server on your TV. It is an Android TV app made for the remote control: memories on the start page, all photos by year, month, week and day, albums, people and a map of all places.

**[▶ Try the preview in your browser](https://lutor-pl.github.io/Velum/)** – a TV in your browser with drawn sample pictures, no Immich server needed.

## Why Velum?

My photos are not in someone else's cloud but on my own server. That works well on the phone – but there was no nice way to look at them together on the TV. Velum closes that gap, in the same calm look as the [Amoenus Launcher](https://github.com/Lutor-pl/Amoenus-Launcher-2.0).

## Features

- **Memories** – the start page shows photos from the same week in earlier years, as a slideshow with soft cross-fades or picture by picture
- **All photos** – a grid with date headings, zoom from day to year and a year bar on the right edge for quick jumps
- **Albums, people, shared albums** – large banners with a carousel below; after "Back" the focus is where you left it
- **Places as a heat map** – a built-in offline map: the more photos at a place, the warmer the color; OK opens the photos of that place
- **Single photo** – a filmstrip that hides after two seconds, an info panel with map, date, camera, exposure and file, and a slideshow with adjustable time
- **Search** directly on the TV
- **At home and on the go** – tries the local address first, otherwise the internet address
- **Several users** – "Who is watching?" with each person's own Immich account and a PIN
- Videos from the server are converted to fit the TV
- **9 languages:** German, English, Polish, French, Spanish, Italian, Portuguese, Dutch, Turkish

| | |
|---|---|
| ![Albums](screenshots/02-albums.jpg) | ![Places](screenshots/03-places.jpg) |
| ![Single photo](screenshots/04-photo.jpg) | ![All photos](screenshots/06-all-photos.jpg) |
| ![Who is watching?](screenshots/07-who-is-watching.jpg) | ![Connect to Immich](screenshots/08-setup.jpg) |

## Download

The ready-made APK is available under [Releases](../../releases).

## Building

Android Studio or `./gradlew assembleRelease`. For your own signing key, put a `keystore.properties` file in the project folder (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`); without it the build is signed with the debug key.

- `app/` – the Android TV app (Kotlin, Jetpack Compose)
- `tools/` – scripts for the offline map data and the icons
- `web/demo.html` – the browser preview with sample pictures

Velum is a private project by Lutor and not an official Immich product.
