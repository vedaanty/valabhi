# Valabhi (वलभी)

**India's paper records, saved and readable. A low-cost archive on a phone.**

Valabhi is an Android app for scanning old paper records. Point your phone at a page. The app
straightens the scan, saves it, reads the text, and translates it into English. Then you can search it
or have it read aloud.

Built for the Open Initiative track of the Sarvam Year-End Hackathon.

**[Website](https://vedaanty.github.io/valabhi/)** · **[2-minute video](https://youtu.be/5PGRHCyBNTE)** · **[Download for Android](https://github.com/vedaanty/valabhi/releases/latest/download/valabhi.apk)**

<img src="site/img/scan.webp" width="200" alt="A new record: one page photographed, Hindi chosen"> <img src="site/img/listen.webp" width="200" alt="A passage outlined on the scan while it is read aloud"> <img src="site/img/search.webp" width="200" alt="An English search finding a Hindi page"> <img src="site/img/catalogue.webp" width="200" alt="A catalogue draft warning about a misread year">

## Why this matters

I care about Indian history surviving, and about who gets to read it. It is written in dozens of
languages and scripts, on paper that is wearing out. When a register or a magazine goes, there is
often no second copy. I think India's history should be preserved by Indian AI, built for Indian
languages, with the finished archive in the hands of the people who kept the paper safe.

Samridhi Seth and Mansha Sharma make the wider case in Swarajya:
[India Could End Up Paying Foreign AI Firms To Read Its Own Archives](https://swarajyamag.com/commentary/india-could-end-up-paying-foreign-ai-firms-to-read-its-own-archives)
(September 2026). They warn that archives may decay before they are digitised, that Indian researchers
may one day buy access to their own heritage, and that Indian languages together make up under 1 per
cent of major web datasets. They ask for state and regional archives to be made machine-readable
before they deteriorate. In their words, "A sovereign AI ecosystem needs Indian compute, Indian models
and Indian knowledge."

Valabhi is a small, working answer to that last part.

## How it works
1. **Scan.** Photograph a page with your phone, or import photos or a PDF, and choose its language. The app crops and straightens the page and never retouches it.
2. **Read and listen.** In about half a minute the text appears under the scan, in the original language and in English. Tap Listen and each passage is outlined on the page as it is read aloud.
3. **Search.** Look for a word in English or the original language, across every page you have saved.
4. **Check the catalogue entry.** The app drafts the title, creator, date and subjects and shows the words it relied on. You compare them with the scan and approve.
5. **Export.** Save the record as a folder or a searchable PDF: the scans, the text, the English, any audio you made, and the catalogue entry. It opens without the app.

## How an archive could use it
Picture a town library with a cupboard of old Marathi magazines, one librarian and no scanner.

- The librarian photographs an issue page by page with their own phone, up to 25 pages to a record.
- The app reads and translates it while they fetch the next one.
- They compare the drafted title, editor and date with the cover, correct them, and approve. The library now has a catalogue.
- A student who does not read Marathi asks about a flood. The librarian searches "flood", opens the page, and shows the scan with the English under it. A reader who cannot see the page can listen.
- They export each issue to the library's computer and a spare drive. If the paper is lost, the record is not.

Reading and translating 200 pages this way would cost about Rs 900 at Sarvam's list prices.

## Sarvam products used

| Step | Sarvam product |
|---|---|
| Read pages, with layout, in 22 Indian languages and English | Document AI |
| Translate every page to English | Sarvam Translate / Mayura |
| Draft a catalogue entry for a person to approve | Sarvam 105B |
| Read aloud on request, in 10 Indian languages and English | Bulbul |

## To the team at Sarvam

Please read the Swarajya article above. You have already built the hard part: models that can read a 1905 Hindi
magazine and an 1869 Marathi book. Here is what would put them to work for every small archive in India:

1. **An archive programme.** Free or at-cost reading for public libraries, trusts and local archives.
2. **Archives keep their own data.** Zero retention as standard for them, and no training on their pages without consent.
3. **Old scripts and old print.** Modi script is not on the list of supported languages. Old forms of ९ are read as ६, which turned 1905 into 1605 in our test.
4. **Older language.** Classical Tamil verse from 1920 could not be translated reliably, and one-letter abbreviations came back as invented sentences.
5. **Work with the public archives,** so what is read becomes part of a shared Indian record and not a set of private copies.

## Why "Valabhi"?
Valabhi, also spelled Vallabhi, was a city and centre of learning in what is now Bhavnagar
district, Gujarat. Around the 5th or 6th century CE (the exact date is disputed), Śvetāmbara Jain
monks led by Devardhigani Kshamashramana met there to put into writing scriptures that had until
then been passed on by memory. The surviving accounts also say that differences between versions
were noted.

That is the job this app takes on for paper: record what could be lost, keep the original beside
every reading of it, and make it possible for more people to read. The name is a tribute; this
project has no religious affiliation.

Background: [Jain councils](https://en.wikipedia.org/wiki/Jain_councils),
[Devardhigani Kshamashraman](https://en.wikipedia.org/wiki/Devardhigani_Kshamashraman).

## Try it
No login or account needed.

### On an Android phone (Android 8 or newer)
1. Open [the website](https://vedaanty.github.io/valabhi/) and tap **Download for Android**, or [download the app directly](https://github.com/vedaanty/valabhi/releases/latest/download/valabhi.apk).
2. Open the downloaded file. If Android asks, allow your browser to install apps. The app is not on the Play Store, so you may also see a safety warning; choose to install anyway.
3. Open Valabhi. Three finished records are already there.

### Quick tour (about 2 minutes)
1. Open **Saraswati, January 1905**, go to page 2 and tap **Listen**. Each passage is outlined on the scan as it is read aloud. Switch between Hindi and English above the text.
2. Go back and search for "Vesuvius". It finds a page printed in Hindi.
3. In the same record, open **A catalogue entry is drafted. Check it.** The app warns that the year 1905 was read as 1605.
4. Tap **Scan a record** and photograph any printed page in an Indian language, or use **Import photos**. Choose its language and tap **Save and read**. The English usually appears in about half a minute.
5. When it is ready, open the menu (three dots) and choose **Export archive folder** or **Export searchable PDF**.

### Without an Android phone
[Browse three archives exported from the app](https://vedaanty.github.io/valabhi/#samples), with scans, text, English and audio. The demo video is on the same page.

### Good to know
- Scanning needs an internet connection. Each phone can read about 12 new pages a day, and there is a shared daily limit. The three included records always work.
- Scanned pages are sent to Sarvam to be read, so please do not scan anything private.

To build it yourself, see [docs/building.md](docs/building.md).
