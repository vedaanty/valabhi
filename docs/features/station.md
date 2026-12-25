# Station

Draft of 2026-12-15. Not yet approved.

## What it is for

The station is the centre of the archive. It takes in pages from phones, turns them into clean
images and searchable text without anyone attending it, keeps everything in plain folders, and
gives the archivist one web page to see, describe and search the collection.

## How it behaves

1. **The installer starts the station with one command and it is ready to use.** On first
   start it asks for a name for the station and a password for its web page.
   - Scenario 1: a laptop with nothing installed but the one prerequisite → installer runs the
     command, opens the address it prints, types "Pune Reading Room" and a password → the
     empty item list appears with a "Pair a phone" button.

2. **The web page is behind the station password; phones are let in by pairing.**
   - Scenario 1: someone on the same network opens the station's address → they see only the
     password prompt.
   - Scenario 2: archivist clicks "Pair a phone" → a code is shown → a phone that scans it can
     send pages; a phone that has not been paired cannot.

3. **Several phones can feed one station at once.**
   - Scenario 1: two operators scan two different books at two stands → both items appear in
     the list and fill up side by side.

4. **Every page received is checked to be intact and kept exactly as the camera made it.**
   - Scenario 1: 400 photos of "Municipal Gazette 1931" arrive → the item's folder holds 400
     original photos, byte for byte what the phone took.

5. **Each item is processed without anyone asking.** From each original the station makes a
   clean page image: cropped to the page, straightened, and, for an open-book item, split into
   left and right pages. It then reads the text of each page in the item's language and
   builds one searchable PDF of the item.
   - Scenario 1: 400 open-book photos of a Hindi gazette → the item ends with 800 page images
     in reading order, 800 pages of text, and one PDF in which searching for a word finds it
     on the page.
   - Scenario 2: 60 single-page photos of English letters → 60 page images, 60 texts, one PDF.

6. **The item list shows where each item stands:** receiving (with a count), waiting,
   processing (with a count), ready, or failed (with the reason).
   - Scenario 1: operator is mid-book → the archivist sees "Receiving, 213 pages so far".
   - Scenario 2: overnight → "Processing, 340 of 800" becomes "Ready".

7. **An 800-page item is ready within three hours of its last page arriving, on an ordinary
   laptop with no special hardware.** Items are processed one after another in the order they
   finished arriving.
   - Scenario 1: 3,000 pages across 10 items arrive by 6 pm → all 10 are ready by 8 am.

8. **The archivist can page through an item, seeing each page image beside its text.**
   - Scenario 1: archivist opens "Municipal Gazette 1931", goes to page 412 → sees the page,
     its text next to it, and can step forward and back or jump to a page number.

9. **The archivist describes each item:** title, creator, date, language, description, and
   rights statement. Title and language come from the phone and can be changed.
   - Scenario 1: archivist sets date "1931", creator "Pune Municipality", rights "Public
     domain" and saves → the values show on the item and are written into its folder.

10. **The archivist can remove a page or move it to another position.** The original photo is
    kept in the folder, marked as removed.
    - Scenario 1: page 57 is a photo of the operator's hand → archivist removes it → the item
      has 799 pages, the PDF is rebuilt without it, and the original photo is still on disk.
    - Scenario 2: pages 90 and 91 were shot in the wrong order → archivist moves 91 before 90
      → the item and its PDF follow the new order.

11. **An item can be processed again from its originals at any time,** for example after the
    language was set wrongly.
    - Scenario 1: an item scanned as English is really Marathi → archivist changes the
      language and clicks "Process again" → the text and PDF are replaced; the originals,
      the description, and the page order and removals are untouched.

12. **Search finds words across every item.**
    - Scenario 1: with 200 items and 60,000 pages, archivist searches "plague" → within two
      seconds, a list of items and page numbers with the line of text around each hit;
      clicking one opens that page.
    - Scenario 2: a search in Hindi script finds Hindi text the same way.

13. **Each item is one folder that makes sense with no software.** It holds the originals,
    the page images, the text of each page, the text with the position of each word, the
    searchable PDF, and one readable file with the description and the history of the item
    (which phone, when received, when processed). The folder is named after the item's title.
    - Scenario 1: someone with only a file browser opens the station's storage → finds
      "Municipal Gazette 1931", opens the PDF, reads the description file in a text editor.
    - Scenario 2: the station's own records are deleted but the folders remain → on restart
      the station rebuilds its item list and search from the folders alone.

14. **Reading text works in English, Hindi and Marathi in the first version,** chosen per
    item. Adding a language is a setting and needs no new version of the software.

## When things go wrong

- **Station switched off while receiving:** the phone keeps what was not confirmed and resumes
  when the station is back; pages already confirmed are intact.
- **Station switched off while processing:** on restart it carries on with the same item. No
  item is left half done or needs a person to restart it.
- **One page cannot be processed** (a black frame, a photo of nothing): that page is marked
  "could not process" and shown as its original photo; the rest of the item completes.
- **The text cannot be read** (unknown script, handwriting): the item still becomes ready, with
  page images and a PDF, and says "No text found" on those pages.
- **Disk nearly full:** the station stops accepting pages while less than 2 GB is free, tells
  the phones and the web page why, and loses nothing already received.
- **Wrong password:** "Wrong password"; after 10 wrong tries in a row, a one-minute wait.

## It must never

- Alter or delete an original photo.
- Add detail to a page image that was not in the photo.
- Send any page, text or usage data anywhere on its own.
- Show a half-received item as ready.
- Accept pages from a phone that was not paired.

## Left out on purpose

- Correcting text by hand.
- Flattening pages that curve into the binding.
- Description fields beyond the six above; fields defined per organization.
- Separate user accounts and roles; a record of who changed what.
- Redaction.
- Automatic mirroring to a second drive (copying the storage folder is the backup).
- Suggesting dates, names or places from the text.
- Deleting a whole item from the web page.

## Decided for you

- One password for the whole station, with no user accounts.
- Removed pages are hidden, never erased.
- Items are processed one at a time, oldest first, with no way to reorder the queue.
- The three starting languages are English, Hindi and Marathi.
- The three-hour and two-second limits above are targets I set; tell me if they are wrong
  for the computers you expect.

## Open questions

None.
