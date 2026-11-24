<div align="center">
	<img width="150px" height="150px" alt="iLauncher" src="https://raw.githubusercontent.com/CrossDarkrix/iLauncher/master/images/iLauncher.png">
</div>

# iLauncher

An iOS-style home screen (launcher) app for Android, written in Kotlin
with framework Views only — no AndroidX, no third-party libraries.

[iLauncher-Extra](https://booth.pm/ja/items/9202866) (paid, ¥400): the full version with extra themes (iOS 6 / iOS 10 and more), Control Center and Notification Center is available on BOOTH. The free version stays at v0.29.2.

# Screenshots

<img src="https://raw.githubusercontent.com/CrossDarkrix/iLauncher/master/images/Screenshot1.jpg" width="320px" height="520px" alt="Screenshot1">
<img src="https://raw.githubusercontent.com/CrossDarkrix/iLauncher/master/images/Screenshot2.jpg" width="320px" height="520px" alt="Screenshot2">
<img src="https://raw.githubusercontent.com/CrossDarkrix/iLauncher/master/images/Screenshot3.jpg" width="320px" height="520px" alt="Screenshot3">

## Features

- Paged 4×6 home grid with free placement, folders (drag to create,
  rename, paged 3×3 contents), and a 4-slot dock that is part of the
  layout (apps and folders move freely between home and dock)
  
- App Library with categories, search, and recently added apps

- Spotlight-style search on swipe-down: apps, contacts, web search, and suggestions from launch history
  
- Widget page plus home-grid widgets (system widgets and built-ins:
  digital clock, analog clock with timezone picker, calendar with
  Japanese holidays, and a wttr.in-based weather widget)
  
- Media widget: spinning record with ripples and a live spectrum ring,
  plus visualizer effects ported from Ultra Lite Desktop Studio
  (bars, rainbow, cyber, aurora, ellipse, wave, minimal, space, flat,
  HUD, glowbeat, cosmic, beat wall, enigmatic, luminance, spotlight,
  hologram, reactive lights, electro, minimal beat, round base);
  frame rate, button/background opacity, accent and background
  colors are adjustable in the launcher settings
  
- Edit mode with jiggling icons, multi-select group moves, per-app
  name/icon/category customization, and app hiding
  
- Notification count badges, launcher settings (icon/label sizes,
  folder icon size, blur, dock glass), and full backup export/import
- 14 page-turn animations (including folder pages), animation speed
  setting, liquid-glass toggle, and Japanese/English language setting
  
- Icons are cached on disk and refreshed only when an app updates

- Home ambient effects, rendered under the icons like a built-in live
  wallpaper, with a dedicated settings screen: rain, snow (dots and
  rotating crystals with their own detailed settings), ripples,
  clouds, moon and a moonlight curtain beam, water and ice surfaces
  with adjustable opacity, a mirror mode that reflects the home
  screen on a wet surface (Uyuni style, adjustable smoothness), a
  weather-linked auto mode, free combinations, scenic layers
  (Chichibugahama mirror beach, Pamukkale terraces, Sahara dunes
  with rolling tumbleweeds), and on-glass effects — rain droplets
  that condense, grow, and run down the pane, and snow that sticks
  to the glass where it lands (falling flakes and frontal splats)
  and melts away

## Build

Requirements: JDK 17, Gradle 8.9, Android SDK platform 35,
Android Gradle Plugin 8.5.2 (declared in the build scripts).

```
gradle assembleDebug
```

The package name in this source release is `com.example.ilauncher`;
change `applicationId` in `app/build.gradle.kts` to your own before
publishing a build.

## Notes

- minSdk 29, targetSdk / compileSdk 35.
- The weather widget uses the free wttr.in service and needs the
  INTERNET permission; everything else works fully offline.
