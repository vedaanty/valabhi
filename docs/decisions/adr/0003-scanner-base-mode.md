---
id: adr-0003
kind: adr
title: The document scanner runs in BASE mode so no filter or ML clean-up touches a scan.
status: accepted
date: 2026-12-25
tags: [capture]
paths: ["app/**/Capture*.kt", "app/**/MainActivity.kt"]
---
ML Kit's FULL mode can erase stains and fingers, and filters alter ink. That breaks "nothing
invented". BASE only crops, straightens and rotates. The scanner does not hand back the
uncropped photo, so the saved scan is the cropped page.
