---
id: adr-0004
kind: adr
title: Catalogue drafts must quote the page, code checks the quote, and only a person can approve an entry.
status: accepted
date: 2026-12-26
tags: [catalogue, trust]
paths: ["core/**/Cataloguer.kt", "app/**/Forms.kt"]
---
On the 1905 Saraswati, Document AI read १९०५ as १६०५ and Sarvam 105B silently "corrected" it to 1905.
It was right, but nobody could have known. The app shows the quote, says when it is not on the
page, and warns when the draft's numbers differ from it or the year is unlikely.
