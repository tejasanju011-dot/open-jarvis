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
- Safe external-browser handoff for web links; remote pages are deliberately not loaded into the privileged WebView.

## Important limits (not hidden)
This is a phone-VR shell, not a complete Android multi-window virtualization layer. Launching a normal Android app currently leaves the VR Activity. A regular third-party app cannot embed arbitrary other apps' live surfaces into independently movable windows. Android's public APIs do not grant a normal app permission to create arbitrary virtual displays and host every other app there. Secure/DRM apps may block capture. Some sites block iframe embedding, and camera passthrough depends on the viewer exposing the rear camera and the device granting permission.

The stereo shell currently duplicates a 2D UI with a small eye offset; it is not yet full stereoscopic 3D scene reconstruction or six-degree-of-freedom tracking. Head orientation is supported; positional room-scale tracking is not. The workspace currently provides draggable/resizable local notes and OCR cards, not arbitrary native-app floating windows. Head-directed gaze is orientation-based; it is not hand tracking or 6DoF. Screen mirroring is not included in this batch.

## Planned implementation phases
1. **Phone VR shell (this branch):** Activity, local secure WebView assets, stereo layout, orientation, camera permission, app discovery/launch handoff.
2. **Real VR workspace:** independent web panels in isolated WebViews without the native bridge, per-eye projection geometry, focus/selection, touch/remote input, calibrated IPD/lens distortion and headset profile settings. The current workspace adds mirrored local notes and OCR output panels.
3. **Native app access:** evaluate Android screen capture + accessibility input as a *single mirrored phone screen* fallback. Keep user-visible MediaProjection consent, foreground service requirements, secure-window exclusions, and explicit privacy indicator. This is not equivalent to arbitrary per-app windows.
4. **Vision:** camera-frame OCR is integrated through ML Kit. MediaPipe hand tracking and consent-based screen mirroring remain separate future integrations and must be tested on the target device. Avoid claiming hand tracking while the phone is occluded or camera permissions are absent.
5. **Testing:** emulator compile/UI tests, then physical Nord CE5 testing inside the actual viewer for lens alignment, camera clearance, thermal behavior, battery, sensor drift, and comfort.

## Reference project
Inspired by the public MIT-licensed [Sudhakaran7/SK-Vision](https://github.com/Sudhakaran7/SK-Vision) concept: browser-based camera passthrough, MediaPipe hand tracking, and floating screens. This integration is a new Android-native adaptation, not a claim that the reference project itself provides Android app virtualization. Preserve the reference MIT license notice if copying substantial source portions; this initial shell is independently written.

## Safety and privacy
- Camera starts only after an explicit user action and Android permission grant.
- No camera frames are uploaded by this shell.
- App launch is an explicit user tap.
- Do not request accessibility permission solely to bypass Android app sandboxing.
- Do not attempt to bypass DRM, FLAG_SECURE, banking-app protections, or OS permission prompts.
