# Archiver (name to be decided)

Draft of 2026-12-15. Not yet approved.

## What it is for

Organizations with little money hold vast paper records: books, periodicals, registers, files.
Archiver lets them turn that paper into a searchable digital archive using a cheap Android
phone on a simple stand, a foot pedal, and one ordinary computer. It is open source, and anyone
can run it without paying for a service or depending on the internet.

It is universal by design: every organization gets the same capture, processing and storage.
What differs between organizations (what they record about each item, which languages they
read, where they publish) is a setting, not a different version of the software.

## Who uses it

- **The operator** sits at the stand, turns pages and presses the pedal. They may not read
  English and are not technical.
- **The archivist** looks after the collection on the station: checks what was scanned,
  describes it, and decides what is published.
- **The installer** sets the station up once. They can follow instructions but are not a
  system administrator.

## The two parts

- **The capture app** runs on the phone. It takes the photos, warns about bad ones on the spot,
  and hands every page to the station. It keeps nothing once the station has it.
- **The station** runs on one computer at the organization. It receives the pages, cleans them
  up, reads the text, stores everything, and shows it in a web page that any browser on the
  same network can open. Publishing is optional: an item can be exported to a folder or drive,
  or sent to the Internet Archive.

## What a day looks like

1. The archivist opens the station's web page; it shows a code. The operator points the phone
   at it once, and the phone and station are paired.
2. The operator starts an item ("Municipal Gazette 1931"), puts it on the stand, and presses
   the pedal once per page. The phone says so at once if a shot is blurred or a page is cut
   off.
3. Pages flow to the station whenever the phone can reach it. The operator moves on to the
   next item without waiting.
4. The station works through its queue. By the next morning each item has clean page images,
   its text, and a searchable PDF.
5. The archivist pages through an item, fills in its description, and searches across
   everything scanned so far.
6. When an item is ready, the archivist exports it or publishes it to the Internet Archive.

## Promises the whole product keeps

1. **The original photo is never changed or thrown away.** Everything else is made from it and
   can be made again.
2. **Nothing invented.** Images are cropped, straightened and split; they are never
   "enhanced" in a way that adds detail that was not on the paper.
3. **The archive outlives the software.** Each item is an ordinary folder a person can open
   and understand with no special program. Copying the folders is a complete backup.
4. **It works with no internet.** Only publishing to the Internet Archive needs a connection.
5. **Nothing leaves the station unless the archivist publishes it.** No page, text or usage
   data is sent anywhere else.
6. **It costs nothing to run** beyond the phone, the stand and the computer. No paid service
   is required for any feature.
7. **No scanned page is lost** because a phone lost its connection, ran out of battery, or the
   station was switched off half way.

## The first version

Aimed at printed books and periodicals, which is where reading the text works well and rights
are simplest. Three features, each with its own doc:

- `features/capture.md`: the phone app.
- `features/station.md`: receiving, processing, storing, browsing and searching.
- `features/publish.md`: export to a folder and publishing to the Internet Archive.

## Not in the first version

- Handwriting.
- Correcting the read text by hand.
- Flattening pages that curve into the binding.
- Each organization defining its own description fields.
- Hiding or redacting parts of a page; separate staff and volunteer accounts.
- A public website of the organization's own.
- Automatic mirroring to a second drive.
- A design for the stand itself (it will be a separate, documented reference design; the
  software assumes only a phone held steady above a page).
