# Publish

Draft of 2026-12-15. Not yet approved.

## What it is for

Once an item is ready and described, the archivist can take it out of the station: as a
package on a folder or drive to hand to someone, or onto the Internet Archive where the public
can read and search it. Publishing is always a deliberate act on one item.

## How it behaves

1. **Only an item that is ready and has a title, a language and a rights statement can be
   published or exported.**
   - Scenario 1: "Municipal Gazette 1931" is ready but has no rights statement → the publish
     and export buttons are greyed out with "Add a rights statement first".

2. **Export writes a complete copy of the item to a place the archivist picks on the station
   computer,** such as a USB drive: the searchable PDF, the page images, the text, and the
   description. The original photos are included only if the archivist ticks "Include
   originals".
   - Scenario 1: archivist exports an 800-page item to a USB drive without originals → a
     folder named "Municipal Gazette 1931" appears on the drive holding the PDF, 800 page
     images, the text and the description file, and the station says "Exported, 1.1 GB".
   - Scenario 2: the same with originals ticked → the folder also holds the 400 photos.

3. **To publish to the Internet Archive, the organization connects its own Internet Archive
   account once.** The station checks the account works before saving it.
   - Scenario 1: archivist pastes the account's keys in settings → "Connected as
     punereadingroom".
   - Scenario 2: the keys are wrong → "The Internet Archive did not accept these keys";
     nothing is saved.

4. **Before anything is sent, the station shows exactly what will become public and asks for
   confirmation.**
   - Scenario 1: archivist clicks "Publish to Internet Archive" → a summary shows the title,
     creator, date, language, rights statement, page count, total size and the public address
     it will get, with "This will be public and cannot easily be withdrawn" → archivist
     confirms → sending starts.

5. **Publishing sends the page images, the searchable PDF, the text and the description. It
   does not send the original photos.**
   - Scenario 1: an 800-page item is published → on the Internet Archive it opens in the
     page-turning reader, is searchable, and shows the description the archivist wrote.

6. **The item shows whether it is published, and where.**
   - Scenario 1: sending is under way → "Publishing, 310 of 800 pages".
   - Scenario 2: it finishes → "Published" with a link to the public page and the date.

7. **A published item that later changes can be published again, replacing what is there.**
   The station says when the public copy is out of date.
   - Scenario 1: after publishing, the archivist removes page 57 → the item shows "Published
     copy is out of date" → archivist clicks "Publish again", confirms → the public copy
     matches.

8. **Publishing costs nothing and sends data only to the Internet Archive, only for the item
   confirmed.**

## When things go wrong

- **The connection drops half way:** the item shows "Publishing paused, will retry"; it resumes
  by itself without sending again what already arrived. After 24 hours without success it
  shows "Publishing failed" with a "Try again" button.
- **The Internet Archive refuses the item** (for example the address is taken): the station
  shows the reason it gave and the item stays unpublished.
- **The export place runs out of room or is unplugged:** "Export failed: not enough room on
  the drive" (or "drive removed"); the partial folder is removed.
- **A folder of the same name already exists at the export place:** the station asks whether to
  replace it and does nothing until answered.

## It must never

- Publish anything the archivist did not confirm, item by item.
- Publish or export an item with no rights statement.
- Send the Internet Archive account keys anywhere but the Internet Archive, or show them
  again after they are saved.
- Mark an item as published before the Internet Archive has all of it.

## Left out on purpose

- Publishing many items in one action.
- Withdrawing an item from the Internet Archive (done on the Internet Archive's own site).
- Wikimedia Commons, Wikisource and other destinations.
- A public website served by the station.
- Checking whether the rights statement is true.

## Decided for you

- Original photos never go to the Internet Archive; they are optional in an export.
- The public address is made from the item's title and can be edited on the confirmation
  screen.
- A rights statement is required but is free text.

## Open questions

None.
