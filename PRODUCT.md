# Image to Text to Speech: Product Overview

This document describes what the app does today, how its screens fit together, and where each feature lives in the code. It is based on the current source, not the Play Store listing. Some of what the [README](README.md) says is out of date.

| | |
|---|---|
| Package | `com.akshayAshokCode.textrecognition` |
| Store listing | [Google Play](https://play.google.com/store/apps/details?id=com.akshayAshokCode.textrecognition) |
| Version in `build.gradle` | `versionName 3.0.0`, `versionCode 9` (not yet released; production is 2.0.0 / 8, from Nov 22, 2025) |
| Platform | Android, `minSdk 24`, `targetSdk 36`, portrait only |
| Stack | Java plus some Kotlin, XML views, ML Kit, CameraX |

The source code and strings tag features with internal milestones (v3.0, v3.5, v4.0, v5.0). These are not the shipped `versionName`.

## What the app is for

The app does two things:

1. **Get text out of the real world.** It reads text from photos, the live camera, PDFs and batches of images, all on the device.
2. **Listen to that text, or any text you type or paste.** It reads text aloud in 30 languages, with your choice of voice, pitch and speed. It can also export the audio or play several texts in a row.

The main users are language learners, people who would rather listen than read (for accessibility or reading difficulties), and anyone turning documents, signs or menus into audio.

## App structure

There is one activity (`MainActivity`) with two swipeable tabs and a Settings button:

```
┌───────────────────────────────────────────┐
│  [ Talk ]  [ Scanner ]                ⚙   │
├───────────────────────────────────────────┤
│  Talk     : type text and listen          │
│  Scanner  : image, PDF, camera to text    │
└───────────────────────────────────────────┘
        ⚙ opens the Settings bottom sheet
```

The tabs share data through `SharedTextViewModel`, which is scoped to the activity. When the Scanner extracts text, it pushes the text and the detected language to the Talk tab.

## Features

### 1. Talk (text to speech)

`presentation/speech/SpeechFragment.java`, `TtsPlaybackService.java`

- **Text input.** A free-text box labelled "What do you want to listen to?".
- **Language.** 30 locales, listed in `data/LanguageRepository.java`: American and British English, Mandarin, Spanish, Hindi, Arabic, Portuguese, Russian, Japanese, German, Korean, French, Persian, Turkish, Italian, Bengali, Telugu, Marathi, Tamil, Urdu, Gujarati, Kannada, Malayalam, Punjabi, Polish, Dutch, Finnish, Swedish, Norwegian and Danish. Which ones actually play depends on the voices installed on the device. If a language isn't supported, the app shows "Language not supported".
- **Voice.** Lists the device's TTS voices for the chosen language, named "Voice 1", "Voice 2" and so on.
- **Pitch and speed sliders.** Each slider maps to `progress / 50`, so the range is **0.1x to 2.0x** and the default is 1.0x. The slider colour changes from low to mid to high. Moving a slider while audio is playing restarts playback with the new value.
- **Talk / Stop.** Playback runs in a foreground service (`mediaPlayback`) and shows a notification with a Stop action, so it keeps going when the app is in the background.
- **Notification permission.** On Android 13 and later, the first tap on Talk or Play All shows Android's notification prompt once. Playback starts whatever the user answers; saying no only hides the notification. The app never asks again.
- **Audio visualizer.** Shows live waveform bars while speech plays (`util/PlayerVisualizerView.java`).
- **Export Audio.** Saves the text as a WAV file to the app's Music folder and opens the share sheet through a `FileProvider`.
- **Queue / playlist** (v5.0, `TtsQueueManager`, `QueueBottomSheet`):
  - **+ Queue** adds the current text. Its title is the first 40 characters.
  - **Queue** opens a bottom sheet with Play All, Clear, and a remove button on each item.
  - Play All reads the items in order. The notification shows "item N of M".
- **Remembered settings.** Language, pitch and speed are saved in SharedPreferences.

### 2. Scanner (image to text)

`presentation/textrecognition/RecognitionFragment.java`, `RecognitionViewModel.java`

**Ways to get text in:**

| Source | How it works |
|---|---|
| Gallery / Camera | Pick or take a photo, crop it (free, square or 16:9) with the `imagecropper` library, then tap **Detect Text** |
| Live camera (v4.0) | Full-screen CameraX preview that recognizes text continuously. **Use This Text** brings the current result back to the Scanner (`livecamera/LiveCameraFragment.java`) |
| PDF Scan (v5.0) | Choose a PDF. Each page is rendered and recognized, with progress shown as "page X of Y", and the results are joined into one text (`PdfBatchScanManager.java`) |
| Batch Images (v5.0) | Choose several images. Each one is recognized and the results are joined into one text |

**Script selection.** The options are Auto-Detect, Latin, Chinese, Japanese, Korean and Devanagari. Auto-Detect runs the recognizers one after another and stops at the first result with 10 or more characters; otherwise it keeps the longest result. Recognition runs fully on the device with ML Kit.

**After a scan:**
- **Copy**, **Share**, and **Send to Talk**, which fills in the Talk tab and switches to it.
- **Language detection.** ML Kit Language ID identifies the language and selects it automatically on the Talk tab ("Language auto-selected: …").
- **Auto-read after scan** (a saved toggle). After a scan the app switches to Talk and starts speaking straight away.
- **Translate** (v4.0). On-device ML Kit Translate into any of the 30 listed languages. The language model downloads the first time each language pair is used (`TranslationManager.java`).

### 3. Settings

`presentation/SettingsBottomSheet.java`, keys in `Prefs.java`

- **Theme:** Dark (the default), Light, or Follow System. It is applied at startup in `App.java`.
- **Font size:** Small, Medium or Large (14, 16 or 20 sp). Applies to the text boxes on Talk and Scanner.

### 4. Home-screen widget (v4.0)

`widget/ScannerWidget.java`. A one-tap "Open Scanner" widget that opens the app on the Scanner tab.

### 5. Platform extras

- **In-app updates.** If Google Play has a newer version, the app starts an immediate update when it launches.
- **Edge-to-edge** layout, with padding for the system bars.

## Main user flows

1. **Photo to speech:** Scanner, then Camera or Gallery, crop, Detect Text, then Send to Talk (the language is already selected), then Talk.
2. **Hands-free reading:** turn on "Auto-read after scan", then scan; the app switches to Talk and reads the text aloud.
3. **Document to audio file:** Scanner, then PDF Scan, then Send to Talk, then Export Audio, then share the WAV.
4. **Listening session:** add several texts with + Queue, then Queue, then Play All, then lock the phone; playback continues.
5. **Foreign sign or menu:** Scanner, then Live, then Use This Text, then Translate.

## Data and privacy

| Data | Where it lives | Leaves the device? |
|---|---|---|
| Preferences (theme, font, language, pitch, speed, auto-read) | SharedPreferences `TTS_PREFS` | No |
| Exported audio | App's Music folder (`getExternalFilesDir`) | Only if the user shares it |
| Queue | In memory only | No |

OCR, language ID and translation run on the device. The translation models are downloaded once per language pair.

Permissions: `CAMERA`, `READ_MEDIA_IMAGES`, and read/write external storage on API 32 and below, `INTERNET`, `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`. The app doesn't use the microphone; the audio visualizer is driven by the speech engine's own output.

## Known gaps and inconsistencies

These are visible in the code today. They are listed here so that product copy and planning match how the app really behaves.

- **The README says the speed range is 0.1x to 3x.** The sliders actually top out at **2.0x**.
- **PDF and batch scans** use only the Latin recognizer, and ignore the script selector. Their results carry no label for the first chunk of text, so if page 1 is blank, the text that comes first is unlabelled even though it's from page 2.
- **Live camera text doesn't trigger language auto-detection** on the Talk tab.
- **The queue is lost** when the app process is killed.
- **Naming:** the launcher label (`app_name`) is "TextRecognition", while the store and README call the app "Image to Text & Text to Speech".
- **Tests:** `app/src/test` and `app/src/androidTest` contain no meaningful tests.

## Code map

```
app/src/main/java/com/akshayAshokCode/textrecognition/
├── App.java                      # applies the theme at startup
├── Prefs.java                    # all SharedPreferences keys
├── data/
│   └── LanguageRepository.java   # the 30 supported locales
├── model/                        # LanguageType, VoiceType, TtsQueueItem
├── presentation/
│   ├── MainActivity.java         # tabs, settings, in-app update, widget deep link
│   ├── SharedTextViewModel.java  # passes text and language between tabs
│   ├── SettingsBottomSheet.java
│   ├── speech/                   # Talk tab, TTS service, queue
│   ├── textrecognition/          # Scanner tab, OCR, translation, PDF/batch
│   └── livecamera/               # CameraX live OCR
├── util/                         # visualizer, pitch/speed mapping
└── widget/ScannerWidget.java
```
