# Archiver

**A low-cost archive for India's paper records, on a phone.**

Photograph a paper record. Archiver keeps the scan, makes it searchable, translates it to English,
reads it aloud on request, and exports files that open without the app.

Built for the Open Initiative track of the Sarvam Year-End Hackathon.

![Sketch of the main screen](docs/img/main-screen.png)

| Step | Sarvam product | Status |
|---|---|---|
| Read pages, with layout, in 22 Indian languages and English | Document AI | Prototype |
| Translate every page to English | Sarvam Translate / Mayura | Prototype |
| Read aloud on request | Bulbul | Prototype |
| Draft a catalogue entry for a person to approve | Sarvam 105B | Planned |

## Status: day 1
The processing and export code in `core/` is an early prototype. It is tested against stand-ins,
not yet against the live Sarvam service, and a review found problems listed in
[PLAN.md](PLAN.md). There is no app to install yet.

Run the tests with a JDK (17 or newer): `./gradlew :core:test`

## Read more
- [Checkpoint 1](docs/checkpoint-1.md): what, who and why
- [Hackathon design](docs/hackathon.md)
- [Decisions](docs/decisions/index.md)

`docs/product.md` and `docs/features/` describe the wider idea this grew from, not this build.
