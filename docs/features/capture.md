# Capture app

Draft of 2026-12-15. Not yet approved.

## What it is for

The operator at the stand photographs one item after another, a page per pedal press, as fast
as they can turn pages. The app's job is to make sure every shot is usable and that every
shot reaches the station.

## How it behaves

1. **A phone is paired with a station once, by pointing it at a code.**
   - Scenario 1: a new phone, station web page showing the pairing code → operator opens the
     app and points the camera at the code → the app shows the station's name and "Paired".
     No account, password or typing.
   - Scenario 2: a paired phone is taken home and brought back the next day → the app opens
     straight to the item list, still paired.

2. **Work is organized as items. An item is one physical thing: a book, a volume, a file.**
   - Scenario 1: operator taps "New item", types "Municipal Gazette 1931", picks "Open book
     (two pages per photo)" and the language "Hindi" → the camera opens, ready for page 1.
   - Scenario 2: operator picks "Single page" for a stack of loose letters → each photo is
     one page.
   - Scenario 3: an item was left at page 212 yesterday → operator opens it from the list →
     the camera opens and the next photo is 213.

3. **One press takes one photo.** The press can come from a foot pedal, the phone's volume
   button, or the button on screen. The app confirms each photo with a sound and a count.
   - Scenario 1: operator presses the pedal → a click sounds within half a second, the count
     goes from 212 to 213, and the camera is ready for the next press within one second.
   - Scenario 2: an 800-page register shot as 400 open-book photos in one sitting → the count
     reaches 400 and every photo is in the item, in the order taken.

4. **The app checks each photo as it is taken and says so at once if it is blurred or the
   page runs off the edge.** The operator decides: retake or keep.
   - Scenario 1: the page moved during the shot → a different sound plays and the screen
     shows the photo with "Blurred. Retake?" → operator presses the pedal again → the new
     photo replaces the blurred one, and the count does not go up.
   - Scenario 2: a foldout map is genuinely wider than the frame, warned as "Page cut off" →
     operator taps "Keep" → the photo stays and the count goes up.

5. **The last photo can be undone.**
   - Scenario 1: operator pressed the pedal twice on the same page → taps "Undo last" → the
     count goes from 214 back to 213.

6. **Photos go to the station on their own whenever the phone can reach it, and the phone
   frees the space only after the station confirms it has each one intact.**
   - Scenario 1: phone and station on the same network → while the operator shoots, the item
     shows "198 of 213 sent" and climbs.
   - Scenario 2: operator scans 3,000 pages across 10 items in a room with no network, then
     walks back in range → sending starts by itself, and each item shows "Sent" when the
     station has all of it.
   - Scenario 3: the connection drops while photo 150 of 400 is half sent → when it returns,
     sending carries on from photo 150; nothing is sent twice and nothing is missing.

7. **The item is shown to the operator in their language.** The first version ships in
   English and Hindi, and following the phone's language setting.

## When things go wrong

- **Battery dies or the app is closed mid-item:** every photo already confirmed with a click
  is still there when the app is reopened, and the item continues from the next number.
- **Phone storage is nearly full:** the app warns when room is left for fewer than 100 more
  photos and refuses to take a photo it could not save, saying why.
- **The station cannot be reached:** capture carries on; the item shows "Waiting for station".
- **The pairing code is not a station's:** "This is not a station code." Nothing changes.
- **The camera permission is refused:** the app explains it cannot work without the camera and
  offers the settings screen.

## It must never

- Lose a photo it has confirmed with a click.
- Delete a photo from the phone before the station has confirmed it intact.
- Change a photo before sending it: the station receives exactly what the camera produced.
- Send anything to anywhere other than the paired station.

## Left out on purpose

- Warnings for glare, fingers in the frame, or a missed or repeated page.
- Reading text on the phone.
- Describing the item beyond its title, layout and language (that happens on the station).
- Moving or inserting pages (that happens on the station).
- iPhone.

## Decided for you

- The three ways to trigger a photo (pedal, volume button, screen) are all always on; there is
  no setting.
- A retake after a warning replaces the flagged photo; a retake at any other time is done with
  "Undo last" then a new photo.
- One phone is paired with one station at a time. Pairing with another replaces the first,
  after everything unsent has been sent.

## Open questions

None.
