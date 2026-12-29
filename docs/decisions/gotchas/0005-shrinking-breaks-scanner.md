---
id: gotcha-0005
kind: gotcha
title: R8 shrinking removes classes ML Kit's document scanner loads by name, so the release build crashed on "Scan a record".
status: active
date: 2026-12-29
tags: [release, scanner]
paths: ["app/build.gradle.kts"]
---
The scanner had been tested only in the debug build. A user hit the crash in 1.0. Shrinking is off
from 1.1. Before turning it on again, add keep rules and test scanning in the release build itself.
