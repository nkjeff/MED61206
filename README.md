# ME61206

Android 15 / ARM64-v8a media manager.

## Build

GitHub Actions builds the debug APK on every push to the default branch and on manual dispatch.

The APK is published as the workflow artifact named **ME61206-debug**.

## Current implementation

- Black background and white text
- FIVE / TEN grid columns
- DATE / SIZE sorting
- OR / AND multi-tag filtering
- Vertical media tags
- MediaStore image and video indexing
- Open media through Android ACTION_VIEW

Target and minimum SDK: Android 15 (API 35).
