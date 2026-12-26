---
id: gotcha-0002
kind: gotcha
title: Compose's produceState keeps its old value when its keys change, so page 1's scan was shown beside page 3's text.
status: active
date: 2026-12-26
tags: [ui, compose]
paths: ["app/**/*.kt"]
---
Found by turning pages on an emulator. Keys restart the producer but do not reset the value. Wrap
in `key(...)`, or check that the value belongs to the current page, as RecordScreen does for text.
