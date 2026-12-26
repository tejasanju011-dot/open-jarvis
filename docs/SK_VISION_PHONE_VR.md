# SK Vision for OpenJarvis — phone-in-headset architecture

## Target hardware
A phone inserted into a completely passive, offline Shinecon stereoscopic VR viewer. The headset has no Wi-Fi, Bluetooth, USB data, operating system, processor, or independent sensors. The phone provides all processing, display, sensors, camera, audio, and optional internet connectivity. The first target is the OnePlus Nord CE5 / Android 16.

## What this first integration provides
- A native Android entry point named **Open SK Vision VR**.
- Landscape, immersive full-screen mode.
- Side-by-side left/right eye workspace layout with a small parallax offset.
- Android rotation-vector sensor forwarding to the workspace.
- Optional standard rear-camera 1× passthrough through WebView camera permission. The ultrawide 0.6× lens is explicitly not a target; camera labels are inspected after permission and an ordinary rear camera is preferred. Android device reporting can still vary, so physical verification is required.
- Installed launcher-app discovery and explicit launch handoff.
- Local quick notes mirrored between the eye views and persisted on-device.
- Camera-frame OCR using the bundled ML Kit text recognizer; frames are passed to the native recognizer on-device and are not uploaded.
- Workspace status and OCR output panels in both eye views.
- Draggable, resizable local workspace cards with pointer-based controls.
- Head-directed gaze cursor that moves with yaw/pitch and includes a dwell progress indicator.
- User-consented Android MediaProjection foreground service. It samples the screen while sharing is active and displays the latest captured frame when SK Vision resumes; this is a preview/snapshot bridge, not live third-party app virtualization.
- Optional MediaPipe Hand Landmarker inference on rear-camera frames, with a one-time model download into app-private storage and subsequent on-device processing. Video-mode tracking is user-started and runs at a low sampling rate; a basic thumb-index pinch state is reported but does not yet trigger UI actions.
- Isolated dual-eye web workspace with two separate WebViews. Remote content has JavaScript enabled for normal site behavior but receives no privileged Jarvis JavaScript bridge; only HTTP(S) navigation is accepted.
- Safe external-browser handoff for web links; remote pages are deliberately not loaded into the privileged WebView.

## Important limits (not hidden)
This is a phone-VR shell, not a complete Android multi-window virtualization layer. Launching a normal Android app currently leaves the VR Activity. A regular third-party app cannot embed arbitrary other apps' live surfaces into independently movable windows. Android's public APIs do not grant a normal app permission to create arbitrary virtual displays and host every other app there. Secure/DRM apps may block capture. Some sites block iframe embedding, and camera passthrough depends on the viewer exposing the rear camera and the device granting permission.

The stereo shell currently duplicates a 2D UI with a small eye offset; it is not yet full stereoscopic 3D scene reconstruction or six-degree-of-freedom tracking. Head orientation is supported; positional room-scale tracking is not. The workspace currently provides draggable/resizable local notes, OCR, hand-landmark cards, and a separate dual-eye browser Activity, not arbitrary native-app floating windows. Hand landmarks are inferred from sampled camera frames; this is not yet a gesture-command system. Screen capture uses Android's explicit consent and foreground indicator, and currently shows the latest captured frame when the user returns to SK Vision rather than a live in-VR stream. Secure/DRM surfaces remain protected. Head-directed gaze is orientation-based, not 6DoF.

## Planned implementation phases
1. **Phone VR shell (this branch):** Activity, local secure WebView assets, stereo layout, orientation, camera permission, app discovery/launch handoff.
2. **Real VR workspace:** independent web panels in isolated WebViews without the native bridge, per-eye projection geometry, focus/selection, touch/remote input, calibrated IPD/lens distortion and headset profile settings. The current workspace adds mirrored local notes and OCR output panels.
3. **Native app access:** a consent-based MediaProjection capture preview is now integrated. A live in-VR stream, multi-panel browser management, and optional accessibility input remain future work. Keep user-visible consent, foreground service requirements, secure-window exclusions, and explicit privacy indicator. This is not equivalent to arbitrary per-app windows.
4. **Vision:** camera-frame OCR and sampled MediaPipe hand landmarks are integrated. Validate model download, latency, heat, battery, hand visibility, and tracking stability on the target device. General gesture classification and high-frame-rate tracking are not yet included; only thumb-index pinch distance is derived from the 21-point hand landmarks. The dual-eye browser is a separate Activity with isolated WebViews, not movable in-place browser surfaces.
5. **Testing:** emulator compile/UI tests, then physical Nord CE5 testing inside the actual viewer for lens alignment, camera clearance, thermal behavior, battery, sensor drift, and comfort.

## Reference project
Inspired by the public MIT-licensed [Sudhakaran7/SK-Vision](https://github.com/Sudhakaran7/SK-Vision) concept: browser-based camera passthrough, MediaPipe hand tracking, and floating screens. This integration is a new Android-native adaptation, not a claim that the reference project itself provides Android app virtualization. Preserve the reference MIT license notice if copying substantial source portions; this initial shell is independently written.

## Safety and privacy
- Camera starts only after an explicit user action and Android permission grant.
- No camera frames are uploaded by this shell.
- App launch is an explicit user tap.
- Do not request accessibility permission solely to bypass Android app sandboxing.
- Do not attempt to bypass DRM, FLAG_SECURE, banking-app protections, or OS permission prompts.


## Coordinated completion pass
- Hand landmark inference now runs on a dedicated single-thread executor instead of blocking the JavaScript bridge while the model downloads and inference runs. Bitmap cleanup is guaranteed, and new requests are rejected cleanly during shutdown.
- MediaPipe video timestamps are made strictly monotonic.
- Stable thumb-index pinch detection now uses consecutive-frame confirmation and a cooldown. A pinch can activate the currently gaze-focused control; a hand cursor is shown while tracking.
- The MediaProjection foreground notification now exposes a direct Stop sharing action, and stopping capture clears the retained screen frame.
- Platform limitations remain explicit: ordinary Android apps cannot embed arbitrary third-party native app surfaces as movable windows; MediaProjection cannot reliably stream another foreground app into SK Vision while SK Vision itself is foreground; true 6DoF and reconstructed stereoscopic 3D need a separately validated rendering/tracking pipeline and supported hardware. These are not claimed as completed.
