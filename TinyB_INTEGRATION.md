# TinyB Integration Summary

## Overview
Successfully integrated the TinyB online media server into VLC Android as a library dependency. Users can now access online media content through the "About" menu item.

## Changes Made

### 1. TinyB Converted to Library (AAR)
- **Location**: `/Users/yiqi/repo/cppcon/TinyB/`
- **Changes**:
  - Converted from Android application to library module
  - Removed all UI activities and services (MainActivity, VodActivity, AudioRenderService, etc.)
  - Created `VatBridge` object as JNI interface to native code
  - Updated JNI function names to match VatBridge class
  - Built as `TinyB-release.aar`

### 2. VLC Android Integration
- **AAR Location**: `/Users/yiqi/repo/videolan/vlc-android/application/vlc-android/libs/TinyB-release.aar`

#### New Files Created:
1. **OnlineMediaActivity.kt** (`/application/vlc-android/src/org/videolan/vlc/gui/onlinemedia/`)
   - WebView-based activity for browsing online media
   - Connects to VAT server at `http://127.0.0.1:6688`
   - Intercepts URLs:
     - `/play` → Opens media in VLC's VideoPlayerActivity
     - `/cache` → Downloads file to device storage
     - `/quit` → Closes activity
   - Waits for server to be ready before loading content

2. **VatService.kt** (`/application/vlc-android/src/org/videolan/vlc/gui/onlinemedia/`)
   - Background service that starts the VAT native server
   - Passes device serial number to native code
   - Runs on port 6688

3. **proguard-tinyb.cfg** (`/application/vlc-android/`)
   - ProGuard rules to keep VatBridge JNI methods

#### Modified Files:
1. **build.gradle** (`/application/vlc-android/`)
   - Added TinyB AAR as dependency
   - Added OkHttp 4.12.0 for downloads
   - Added proguard-tinyb.cfg to release build

2. **settings.gradle** (root)
   - Added flatDir repository pointing to `application/vlc-android/libs`

3. **AndroidManifest.xml** (`/application/vlc-android/`)
   - Registered OnlineMediaActivity
   - Registered VatService

4. **AndroidManifest.xml** (`/application/app/src/main/`)
   - Added `tools:overrideLibrary="cn.piczx.cppcon"` to allow TinyB (minSdk 29) in VLC (minSdk 17)

5. **MoreFragment.kt** (`/application/vlc-android/src/org/videolan/vlc/gui/`)
   - Changed "About" button to launch OnlineMediaActivity instead of SecondaryActivity

## How It Works

1. User taps "About" in VLC's More menu
2. OnlineMediaActivity starts VatService
3. VatService calls `VatBridge.startVatCPP(serial)` which starts the native VAT server
4. OnlineMediaActivity waits for `VatBridge.serverReady()` to return 1
5. WebView loads `http://127.0.0.1:6688/`
6. User browses media folders/files in WebView
7. When user clicks a media file:
   - `/play` URL → VLC's VideoPlayerActivity opens and plays the media
   - `/cache` URL → File downloads to device Downloads folder
   - `/quit` URL → Activity closes

## Build Instructions

```bash
cd /Users/yiqi/repo/videolan/vlc-android
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew assembleDebug
```

APK location: `/Users/yiqi/repo/videolan/vlc-android/application/app/build/outputs/apk/debug/app-debug.apk`

## Technical Notes

- **minSdk Compatibility**: TinyB requires minSdk 29 (due to OpenSSL library), but VLC supports minSdk 17. Used `tools:overrideLibrary` to force inclusion. The online media feature will only work on API 29+ devices.
- **Native Libraries**: The AAR includes `libVAT.so` and `libjsoncpp.so` for arm64-v8a and armeabi-v7a architectures.
- **Network**: Uses cleartext HTTP traffic to localhost (127.0.0.1:6688). Already allowed in VLC's manifest.
- **ProGuard**: JNI methods are protected from obfuscation in release builds.

## Testing

1. Install the debug APK on an Android 10+ (API 29+) device or emulator
2. Open VLC
3. Navigate to "More" tab
4. Tap "About" button
5. Wait for the media browser to load (may take a few seconds for server to start)
6. Browse folders and click media files to play them in VLC
