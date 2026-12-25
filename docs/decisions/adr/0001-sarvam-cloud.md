---
id: adr-0001
kind: adr
title: The hackathon edition sends pages to Sarvam's cloud, setting aside the offline promise in product.md.
status: accepted
date: 2026-12-25
tags: [privacy, sarvam, scope]
paths: ["core/**/Sarvam*.kt", "core/**/Pipeline.kt", "docs/product.md"]
---
The hackathon judges how central Sarvam is, and its OCR has no documented offline version. The
app tells the user before anything is sent. A small server holds the key and caps use (changed on
2026-12-25 from users supplying their own, so that judges can try it); no key is ever committed or
built into the APK. Sarvam's docs give two retention periods (8 and 45 days), so
the app states the longer one.
