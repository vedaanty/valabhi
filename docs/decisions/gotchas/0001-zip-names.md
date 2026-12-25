---
id: gotcha-0001
kind: gotcha
title: Common unzip tools garble non-ASCII file names from Java zips, which breaks the BagIt checksum list.
status: active
date: 2026-12-25
tags: [export, bagit]
paths: ["core/**/Exporter.kt"]
---
Found by extracting a bag with Info-ZIP `unzip` on Linux: a Devanagari PDF name came out as
mojibake and `sha256sum -c` failed. Keep every path under data/ ASCII. The outer folder may carry
the title because no manifest refers to it.
