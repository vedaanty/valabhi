---
id: gotcha-0004
kind: gotcha
title: Given a one-letter abbreviation, Sarvam Translate invents a sentence, so such text must stay as printed.
status: active
date: 2026-12-26
tags: [translation, sarvam, trust]
paths: ["core/**/Pipeline.kt", "core/**/Text.kt"]
---
In the 1920 Tamil almanac, weekday abbreviations came back as "I am very happy that you have
recovered". Lone letters are no longer sent, and a reply over four times its source's length is
refused. Shorter inventions can still get through, which is why the English is always labelled as machine-made.
