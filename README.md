# DSH — DeepSeek Harness for Android

A tiny, single-purpose Android shell around the DeepSeek Harness web UI that runs
on your own machine and is published at **https://dsh.rayanstorebd.com**.

It is deliberately thin: the web app *is* the product. This app only gives it

* a home-screen icon and a full-screen WebView (no browser chrome),
* the HTTP basic-auth gate the reverse proxy asks for — asked once, then remembered,
* file uploads for the composer (documents, images, camera),
* in-app back navigation and external links opened in the browser,
* a friendly "PC is offline" page instead of a blank WebView error.

## Install

1. Open **[Releases](../../releases)** and download the newest `app-debug.apk`.
2. Allow "install unknown apps" for your browser when Android asks.
3. Open the app and type the proxy password once.

## How it is wired

```
phone app  →  https://dsh.rayanstorebd.com   (HTTPS, nginx + basic auth)
           →  reverse SSH tunnel 127.0.0.1:3081
           →  the PC running `dsh web` on 127.0.0.1:3080
```

The server side lives outside this repo; the app only needs the public host name.

## Build it yourself

```bash
gradle assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
```

Android Studio: open this folder, let it sync, then **Run**.

`minSdk` is 26, `targetSdk` 34, Kotlin, no third-party SDKs beyond AndroidX and
Material.

## Configuration

The host is a constant in `MainActivity.kt`:

```kotlin
private const val HOST = "dsh.rayanstorebd.com"
```

Change it there if the deployment moves.
