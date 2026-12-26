---
id: gotcha-0003
kind: gotcha
title: Sarvam Translate mishandles lone words, sometimes answering with talk about the text instead of a translation.
status: active
date: 2026-12-26
tags: [translation, sarvam]
paths: ["core/**/Pipeline.kt", "core/**/Text.kt"]
---
Live result: सम्पादक gave "The translation of the input text ... is 'editor'". A page's short lines
sent together, one per line, came back right. We check the line count, fall back to single
requests, and refuse replies that match `Text.withoutChatter`.
