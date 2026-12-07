# UI reference notes

The supplied `docs/img/appdemo.png` is the desktop ntsc-rs reference. Its visual structure is retained conceptually in the Android Compose editor:

- dark editor surface;
- a dedicated effect/settings workspace;
- a large image/video preview;
- preview enable/disable and split comparison;
- transport controls and timeline seeking for video;
- separate preset and render workspaces;
- export settings and render progress.

On portrait phones, the preview sits above the Tweak / Presets / Render tabs so the controls remain usable on a narrow display. In landscape, the editor switches to a side-by-side arrangement with settings on the left and preview on the right, echoing the desktop reference.

The Compose implementation is in `app/src/main/java/com/ntscrs/android/EditorScreen.kt` and `SettingsUi.kt`.
