---
id: adr-0002
kind: adr
title: An item's folder is the only source of truth; there is no database.
status: accepted
date: 2026-12-25
tags: [storage]
paths: ["core/**/Store.kt", "core/**/Model.kt"]
---
item.json, pages/, text/ and audio/ hold everything. Writes go to a temporary file and are then
renamed. Files under pages/ are never rewritten.
