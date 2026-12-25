# Archiver for Android: hackathon edition

Built for the Open Initiative track of the Sarvam Year-End Hackathon (ends 12 AM IST, 30 December 2026).
It borrows the principles of `product.md` but is a different product: one phone, no station.

It is for small libraries, trusts, municipal offices and local archives; family papers are a second use.

Photograph or import any Indian document. Archiver keeps the scan, reads it with Sarvam
Document AI, translates it to English, optionally reads it aloud with Bulbul, and exports a
folder that makes sense without the app.

| Step | Sarvam product |
|---|---|
| Read the page, with layout and reading order, in 22 Indian languages and English | Document AI (Sarvam Vision) |
| Faithful English, all 22 languages | Sarvam Translate |
| Everyday English, 10 languages | Mayura |
| Draft title, date, type and subjects, for a person to approve | Sarvam 105B |
| Read aloud on request, 10 Indian languages and English | Bulbul v4 Flash |

## What it promises
1. The saved scan is never altered after capture. Everything else can be made again from it.
2. Nothing invented. No image "enhancement"; descriptions of pictures are labelled as
   machine-written; translation is always shown as separate from the transcription.
3. The archive outlives the app: exports are BagIt bags of ordinary files with checksums.
4. An interrupted job carries on where it stopped and does not pay twice for finished work.

## What differs from `product.md`
Pages are sent to Sarvam's servers, and using the service costs credits. The app says so before
the first scan. There is no station, pedal, pairing or Internet Archive upload.

## Agreed design (25 December 2026)
- The app opens on the collection: search, records, one scan button.
- Every page is translated to English; audio is made only when asked for, then kept.
- Catalogue drafts are marked as machine-written until a person approves them.
- Judges get finished sample records, a capped server that holds the key, and a web page with the
  APK, the video and an exported archive to browse.
