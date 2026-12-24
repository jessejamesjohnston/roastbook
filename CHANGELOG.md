# Changelog

All notable changes to Roastbook are recorded here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow the app's
`versionName`. Versions 0.2.0 to 0.3.5 were private test builds and were not published.

## [0.5.1] - Unreleased

### Fixed

- A backup that fails for a passing reason (Drive is offline or busy, its app is being updated, the
  storage is full) no longer turns backups off. Roastbook keeps the folder and tries again: twice
  the same day, then every day. One failed save used to be enough to forget the folder for good.
  Backups now turn off only when Android no longer lets Roastbook use the folder, when Android
  reports that the folder was deleted from the device's own storage, or when its storage app can't
  name the files as Roastbook needs.
- Settings mentions a failed backup only once the last good one is three days old, or if there has
  never been one. It used to say so in red after one failed night.
- Unfinished files over a day old that failed backups left in the folder are deleted after the next
  good backup.

## [0.5.0] - 2026-12-23

### Added

- Insights, from the new button at the top of the journal: your average score by country, process,
  roaster and roast level, with your clearest favorite in one sentence. A value needs two coffees
  to get an average and three to be called a favorite. Tap an average to see those coffees in
  the journal.
- The journal can be filtered by roast level.

### Changed

- The download is half the size. A release is now two files: `arm64-v8a` for phones, tablets, and
  Googlebooks and Chromebooks with an ARM processor (Snapdragon or MediaTek), and `x86_64` for those
  with an Intel or AMD one. Either installs over the version you have; if Android refuses one, take
  the other.
- In a wide window (a tablet, a foldable, a Googlebook) the page beside the list opens on your
  newest coffee, or the newest one a filter or search leaves. It used to be empty until you picked
  one. The list is narrower and the page has more of the window.
- In a wide window Add a coffee is a button in its own row under the list. The round button used to
  cover a coffee's score.
- A journal with no coffees shows only how to start. Search, filters and the sort chips appear with
  the first coffee.
- Pages open one way and go back the other, in under a third of a second. They used to dissolve into
  each other for more than twice that. A back gesture slides the page off the one under it. With
  Android's animations off, pages change at once.
- Small text is a little larger: chips, hints, tasting notes and the counter under the title.
- Restoring a backup asks "Replace everything in Roastbook?" and says that nothing else on the
  device changes. It used to say "on this device".
- The rating sheet says "Not rated" where the overall score will be. It used to show a dash.
- Settings, About says what happens to your coffees in one sentence instead of three. The privacy
  page it opens lists everything the app contacts.

### Fixed

- The journal's "Backups are off" reminder is one line, with its Choose folder button set apart from
  it. The sentence ran to a second line and into the button.
- A quick double tap on a page's back arrow went back twice and left the app on an empty screen. It
  goes back once now, and a double tap on a button opens its page once.
- A setting saved at the moment a screen opened could show its old value there until the next change.
- At a large text size, Settings broke the backup folder's name letter by letter beside its button.
  The button now goes under the name.
- With a screen reader, the chosen sort chip can be pressed again to turn the order round. It was
  announced as already chosen, with nothing to press. It now says the order it is in, and says the new
  one when it changes.
- With notifications refused, turning on the weekly update check no longer says the same thing twice
  in Settings, once at the top and once under the switch.

## [0.4.3] - 2026-12-14

### Added

- With a keyboard, Escape closes the Filters sheet, the rating sheet, and the "Have you tried it
  yet?" question, as Back does. The rating sheet closes without saving, and the question closes
  without an answer.
- With a keyboard, Ctrl+Z puts back a photo you just removed while adding a coffee, for as long
  as Undo is offered. Android's list of keyboard shortcuts names it.

### Changed

- In the journal with a keyboard, focus starts on Filters, then Settings, the search field, and
  the chips. In a wide window it used to start on the search field, so Filters and Settings came
  last, after the add button.
- Settings, About: the Check weekly switch ends in line with the arrows on the rows above and
  below it. It stood about 2dp past them.

### Fixed

- Restoring from a backup file that was cut short, or whose contents are broken, now says the
  backup is damaged and to try an older one. It used to say the folder couldn't be reached.
- The Gemini API key field in Settings is no longer offered to Android's autofill. Reaching it
  with Tab used to ask autofill for suggestions, which a password manager could show over the
  page.

## [0.4.2] - 2026-12-04

### Changed

- Settings, About: Check for updates and Check weekly are now one row, as in every Merriment Labs
  app. Select the row to check now; the switch at its end checks weekly (it stays on if you had
  turned it on). The answer appears in a bar at the bottom of the screen, and a newer version's
  page opens only when you select View release, never by itself.
- Turning on the weekly check explains the notification in one sentence under the row, with Not
  now and Continue, before Android asks. Left unanswered, it shows again the next time you open
  Settings, for as long as Android would still ask, including after you refused once.
- A screen reader hears the weekly switch as one control, "Check weekly", with its state.
- With a keyboard, the answer bar's buttons (View release, then Close) come right after Check for
  updates when you press Tab. The bar never takes the focus itself, and closing it from the
  keyboard puts the focus back on Check for updates.
- The weekly check asks GitHub nothing while notifications can't be shown, including when only
  the App updates notifications are turned off.
- On Android 12, when Roastbook's notifications are off, Settings says what can't show and offers
  Open Settings.
- The update check follows no redirect. Connecting and each read give up after 15 seconds, an
  answer still arriving 30 seconds after the start is dropped as a failed check, and no more of
  the answer is read than a release needs.

## [0.4.1] - 2026-11-28

### Added

- A coffee's photos open full window from its page: tap the bag photo or any photo in the strip.
  Swipe, the side buttons or the arrow keys move between them; pinch, double tap, the scroll wheel
  or + and - zoom; Back, Escape or Close return to the page.

### Changed

- On a Googlebook, links that leave the app (About, a roaster's site) open in your
  browser as a normal tab. Phones and tablets keep the in-app browser tab, or use the browser when
  none is available.
- When the built-in AI needs a break after reading several bags in a row, or Android pauses it to
  save battery, the bag keeps reading: it says which, and when it will try again (after a minute,
  then two, never longer than five). With the on-device reader downloaded, the reader reads the
  bag at once instead, and the page says so. Your Gemini key is never used just because the
  built-in AI is resting. It no longer reports the built-in AI as failing.

- When the built-in AI isn't ready yet (its first download, or just after a system update),
  Roastbook keeps trying for about 15 minutes instead of 11 before reading the label text, and
  says Android is getting it ready rather than that it is downloading.

- When a reader leaves a field blank that the label text names (country, process, varietal,
  elevation and the like), Roastbook fills it with its guess from the label text and says which
  fields are guesses. It never replaces a value the reader or you set.

- The rating sheet says why Save is off until aroma, flavor, and finish are rated ("Rate all three
  to save" where the full sentence won't fit), and with large text on a narrow phone its buttons
  keep their words on one line.

### Fixed

- On a Googlebook Roastbook is a normal resizable window, like other apps (it asks
  for 1040 by 700 dp, and goes down to 320 dp). Android remembers the size a window had, so if
  Roastbook was full screen before, un-maximize it once.
- The intro can be stepped back through: a Back button on every page after the first, and the
  system Back or Escape go back exactly one page. Settings has "Show the intro again" under Getting started.
- Before Android asks for notifications (a reminder, the reader's download, Check weekly) or the
  camera, the reason now comes as a proper dialog with a title, Not now, and Continue, which is the
  only way on to Android's question. Check weekly used to ask with no reason at all.
- After "Not now" to a notification reason, or a refusal, the top of Settings says what can't show
  (reminders, the update notice, the download's progress, whichever are in use) and offers "Allow
  notifications", or "Open Settings" once Android no longer asks. A reason answered "Not now" isn't
  shown again.
- With a keyboard, every button, row, chip and card shows a clear 3 dp ring in the accent color
  where the focus is. A question that deletes or replaces something starts with Cancel focused.
- On a Googlebook the window's title bar takes the page's color, light or dark, and
  follows the theme chosen in Settings. Over the photo viewer and the camera it turns black, so its buttons
  stay visible, and the intro's Skip and the camera screen's title no longer sit under it.
- Settings keeps its title and back button in the same centered column as its cards on a wide
  window, and its rows, About block and copyright line use the sizes the other Merriment Labs apps
  use. A line under Backup says what Android's own backup carries.
- A refused Gemini key is said under the key field, which turns red, and clears once you edit it.
- Notifications show a one-color Roastbook icon in the status bar instead of the full launcher art.
- The "Show only" sheet's date row reads like its other rows, and every date choice, "Any time"
  included, is a chip that shows when it is chosen.
- The "Show only" sheet opens all the way, so on a laptop window its last row, the date choices, is
  never cut off at the bottom; in a short window it scrolls to them.
- A bag size that can't be right (often a misread gram figure, such as 3409 g for a 12 oz bag)
  gives way to the net weight printed on the label, when the label states it clearly. A bag size
  you typed is never changed.
- A tasting note that repeats a process of more than one word (such as "Lychee carbonic
  maceration") is dropped.
- A reading from your own Gemini key that wasn't the JSON asked for no longer clears values an
  earlier reading filled, as with the other readers.
- Dates, times and numbers inside the app's text (the restore question, the journal and coffee
  page dates, retry times, counts, scores and download sizes) are English, like the rest of the
  app, whatever the device's language: English digits, and "coffee" or "coffees" chosen by English
  rules (a French device no longer reads "0 coffee").
- With very large text on a narrow phone, the journal's title and coffee names no longer break in
  the middle of a word.
- A one-line note on a coffee's page, such as "Read by the on-device reader", is no taller than its
  line.

## [0.4.0] - 2026-11-25

The first public release.

### Added

- Photograph a bag (as many photos as you like) and Roastbook reads the label on the device:
  roaster, coffee, origin, region, producer, process, varietal, elevation, roast and tasting
  notes. Every field is a suggestion you can edit, and each coffee says how it was read.
  Placeholder words and stray JSON punctuation in a model's answer are never saved as a value,
  and a roast date without a single digit is left blank (any other is kept as printed).
- Reading falls back in order: the phone's built-in Gemini Nano, the on-device reader (an open
  model you can download once, 2.6 GB, for phones with 8 GB of memory or more), Gemini with your
  own API key, then a marked guess from the printed text. Both the built-in AI and the on-device
  reader run entirely on the device.
- Settings, On-device reader: shown on every device that can run the reader, whether or not it
  has a built-in AI. Where it does, a switch (off by default) has the reader read bags in place
  of the built-in AI, once it is downloaded. Canceling the download or deleting the reader turns
  the switch off. The download says it is starting over a moving bar until the first bytes
  arrive, then shows a bar that fills as they do. Once the reader has run, its folder also holds
  the runtime's cache (about 1 GB), and Settings says how much of the size on disk that is;
  Delete removes it with the model.
- When the built-in AI reads a bag poorly (an answer that is not the JSON asked for, or one that
  names neither the roaster nor the coffee) and the on-device reader is downloaded, the reader
  reads it too, and the reading with more fields is kept. On a tie, the reader's reading is kept
  when its first answer was valid JSON and the built-in AI's was not.
- After a poor reading by the built-in AI, or one that times out, a coffee's page offers the
  on-device reader in place, with its size, that it runs on the device, and whether it downloads
  over Wi-Fi only or also over mobile data. Download makes the reader this device's choice and
  reads that bag again when it arrives, along with any other bag the built-in AI reads poorly
  meanwhile. Until then the card follows the download (progress, paused, waiting for Wi-Fi, or
  why it failed) and can cancel it while it runs, waits, or is paused. When it failed, the card
  offers Try again, or Not now, which stops that bag waiting and leaves the partial download
  and the switch for Settings to retry or cancel. Not now on the offer is remembered for that
  bag, and after two of those the offer stops. When the reader's first answer is valid JSON,
  its reading replaces the fields the built-in AI filled or changed from an answer that wasn't
  the JSON asked for, or leaves them blank where it has nothing. Fields you edited stay, and so
  does a value from an earlier clean reading that the broken answer left as it was.
- Rate each coffee on aroma, flavor, acidity, body, and finish, with an overall score, notes,
  price, and whether you would buy it again. A rating saves once aroma, flavor, and finish are
  set. A reminder to rate it, and one second look after your first rating.
- Search, sort and filter the journal; rows tinted with each bag's colors.
- Backups: Android's backup carries the journal, and a zip with full photos can go to a folder
  you choose, daily or on demand, with a verified restore.
- Two panes on tablets and foldables, a dark theme, a high-contrast mode and reduced motion.
- Settings, About: Check for updates asks GitHub for the latest release and opens its page
  when it is newer. A Check weekly switch (off by default) does the same once a week and posts
  one notification per new version. The app never downloads an update itself.
