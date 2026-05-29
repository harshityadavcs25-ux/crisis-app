# Multimodal Chat Input — Design Spec

**Date:** 2026-05-29
**Status:** Approved
**Scope:** Add image, audio, and document input to Crisis Companion chat via LiteRT-LM's native multimodal API.

---

## Overview

Crisis Companion currently only sends text to Gemma 4 E2B despite the model being natively multimodal. This feature adds full multimodal input: camera/gallery images, voice-note audio recording, and document (PDF/text) analysis — all processed entirely on-device.

---

## Data Model

### Message (updated)

```kotlin
data class Message(
    val role: Role,
    val text: String,
    val attachments: List<Attachment> = emptyList(),
    val inProgress: Boolean = false,
)

sealed class Attachment {
    data class Image(val uri: Uri, val thumbnail: Bitmap?) : Attachment()
    data class Audio(val uri: Uri, val durationMs: Long) : Attachment()
    data class Document(val uri: Uri, val name: String, val sizeBytes: Long) : Attachment()
}
```

### Engine Config (updated)

```kotlin
val cfg = EngineConfig(
    modelPath = file.absolutePath,
    backend = if (preferGpu) Backend.GPU() else Backend.CPU(),
    visionBackend = Backend.GPU(),   // NEW — CPU fallback on failure
    audioBackend = Backend.CPU(),    // NEW
    cacheDir = appContext.cacheDir.absolutePath,
)
```

### ChatSession.stream() (updated)

```kotlin
fun stream(userPrompt: String, attachments: List<Attachment> = emptyList()): Flow<String>
```

Builds `Contents.of(...)` with:
- `Content.ImageFile(path)` for images
- `Content.AudioFile(path)` for audio
- `Content.Text(text)` for the user's text prompt
- PDF pages rendered as images via `Content.ImageFile(pageN.jpg)`

---

## UI: Input Area

### Attachment Bar

Horizontal row of 4 icon buttons below the text field:
- Camera (launch camera via `TakePicture` contract)
- Gallery (launch photo picker via `PickVisualMedia`)
- Voice (open recording panel)
- Document (launch SAF file picker)

### Attachment Preview Strip

Horizontal scrollable row above the text field showing pending attachments:
- Images: small thumbnail with X to remove
- Audio: mic icon + duration with X to remove
- Documents: file icon + filename with X to remove
- Max 5 attachments per message

### Voice Recording Panel

Replaces the input area when recording:
- Red recording indicator + waveform animation + elapsed time
- Cancel button (discard) and Send button (attach recording)
- After send: returns to normal input with audio attachment in preview strip

---

## UI: Message Bubbles

### Image Bubbles
- Rounded thumbnail, max 240dp width, aspect ratio preserved
- Multiple images stack vertically with 4dp spacing
- Tap to open full-screen zoomable viewer

### Audio Bubbles
- Mini-player: play/pause button + progress bar + duration label
- Playback via `MediaPlayer` with local file URI

### Document Bubbles
- File chip: icon + filename + size
- Tap to open via Android's default handler (`ACTION_VIEW`)

### Assistant Bubbles
- Unchanged: text-only with existing streaming behavior

---

## File Handling

### Storage
- All attachments saved to `context.cacheDir/attachments/`
- Naming: `img_<timestamp>.jpg`, `aud_<timestamp>.wav`, `doc_<timestamp>.<ext>`
- Lifecycle: cache-only, cleaned up by OS or on conversation clear

### Image Processing
- Camera/gallery images resized to max 2048x2048 before sending to engine
- Format: JPEG for size efficiency

### Audio Recording
- Format: PCM/WAV, 16kHz, mono, 16-bit
- Max duration: 2 minutes
- API: `AudioRecord`

### Document Processing
- PDF: render pages as JPEG bitmaps via Android `PdfRenderer`, send as `Content.ImageFile`
- Limit: first 5 pages max
- Text files (.txt, .md): read contents, pass as `Content.Text`

---

## Share Intent

### Manifest

```xml
<intent-filter>
    <action android:name="android.intent.action.SEND" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="image/*" />
    <data android:mimeType="audio/*" />
    <data android:mimeType="application/pdf" />
    <data android:mimeType="text/*" />
</intent-filter>
<intent-filter>
    <action android:name="android.intent.action.SEND_MULTIPLE" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="image/*" />
</intent-filter>
```

### Flow
1. User shares from another app -> Crisis Companion appears in share sheet
2. MainActivity receives intent, extracts URI(s)
3. Copies to internal cache (shared URIs are temporary)
4. Navigates to Chat tab with attachment(s) pre-loaded
5. User adds optional text and sends

---

## Permissions

| Permission | Purpose | Runtime request? |
|------------|---------|-----------------|
| `RECORD_AUDIO` | Voice note recording | Yes, when mic button first tapped |
| Camera | Photo capture | No (using `TakePicture` contract with FileProvider) |
| Gallery | Photo picker | No (photo picker API, no permission needed API 29+) |
| Documents | SAF picker | No (system picker handles access) |

---

## Constraints & Limits

| Constraint | Value | Reason |
|------------|-------|--------|
| Max attachments per message | 5 | Memory pressure from vision processing |
| Max image resolution | 2048x2048 | Engine memory + processing time |
| Max audio duration | 2 minutes | On-device inference limits |
| Max PDF pages | 5 | Each page becomes an image; memory |
| Max document size | 10 MB | Prevent cache bloat |

---

## Error Handling

| Scenario | Behavior |
|----------|----------|
| No camera hardware | Hide camera button |
| Mic in use / unavailable | Toast: "Microphone unavailable" |
| Image > 20 MB | Auto-compress to 2048px |
| PDF > 5 pages | Dialog: "Only first 5 pages sent" with Continue/Cancel |
| Vision backend init fails | CPU fallback (existing pattern) |
| Audio backend init fails | Error message, attachment still shown but not processed |
| No model on disk | Existing "No AI model" pane |
| Corrupted/unreadable file | Drop with toast: "Could not read file" |
| OOM during PDF render | Reduce to 3 pages, retry once |
| Shared files exceed 5 limit | Take first 5, toast remainder ignored |
| Unsupported file type shared | Toast: "Unsupported file type" |

---

## Not In Scope

- AI-generated images/audio (Gemma 4 is text-output only)
- Speech-to-text transcription display (audio goes directly to model)
- Persistent attachment storage (cache-only lifecycle)
- Video input
- Cloud processing fallback

---

## New Files

| File | Purpose |
|------|---------|
| `feature/chat/Attachment.kt` | Sealed class + utilities |
| `feature/chat/AudioRecorder.kt` | WAV recording via AudioRecord |
| `feature/chat/AttachmentBar.kt` | Composable: attachment buttons + preview strip |
| `feature/chat/VoiceRecordingPanel.kt` | Composable: recording UI |
| `feature/chat/ImageViewer.kt` | Full-screen zoomable image viewer |
| `feature/chat/PdfPageRenderer.kt` | PDF -> JPEG page extraction |
| `feature/chat/AudioPlayerBar.kt` | Mini-player composable for audio bubbles |

## Modified Files

| File | Change |
|------|--------|
| `feature/chat/ChatSession.kt` | Accept attachments, build multimodal `Contents` |
| `feature/chat/ChatViewModel.kt` | Handle attachment state, pass to session |
| `feature/chat/ChatScreen.kt` | New input layout, rich bubbles |
| `feature/chat/LlmRuntime.kt` | Add vision/audio backends to EngineConfig |
| `AndroidManifest.xml` | RECORD_AUDIO permission, share intent filters, FileProvider |
| `MainActivity.kt` | Handle incoming share intents |
| `res/values/strings.xml` | New string resources |
