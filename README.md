# Dealer Desk

An Android app for running a small used-car lot, modeled on what DealerCenter shows on its dashboard:
deals (pending, contracts in transit), inventory (active cars, cars needing attention, missing titles)
and customers (follow-ups due, open leads).

Without an account everything stays on the phone, and the only network call is the free NHTSA VIN decoder.
Sign in under Settings > Website account to share cars, customers, deals and photos with the dealership's
website and the team's phones. It works offline and catches up. Scanning a VIN or
license happens on the phone. Back up from Settings (JSON file you keep), and export CSV.

## Install
Download `DealerDesk.apk` from the repo's **latest** release on the phone, open it and allow the install.

## Build
GitHub Actions builds every push to main: unit tests, signed release APK, then an emulator click-through
(`tools/ui_test.py`). Results (screenshots + report) are kept with each run on GitHub (`test-results-…`); the APK is posted to
the `latest` release only when the emulator test passes.

Unit tests that share records with the website need the Firestore emulator jar and Node:
`gradle :app:testReleaseUnitTest -Pemu=/path/to/cloud-firestore-emulator.jar` (sharing tests are skipped without it).

## Libraries
- Google ML Kit (on-device barcode scanning and text recognition, free) with CameraX for VIN barcodes, the printed VIN and PDF417 license scanning.
- NHTSA vPIC (free US government API) for VIN details.
- Deal math ported from In-House Finance.
- PDF.js by Mozilla (Apache License 2.0), in `web/vendor/pdfjs/`, draws the dealership's own PDFs on the website. The phone app uses PDFBox for the same.

## Website version (each dealership gets its own account)
`web/` is the Dealer Desk website on Firebase. Anyone can sign up, create a dealership and invite their team
(owner, manager, sales). Each dealership only ever sees its own cars, customers and deals.

- **Core:** dashboard, inventory with photos and VIN decode, customers, deal desk (same math as the phone app), approvals, team.
- **Add-ons** (Settings & add-ons): CRM (leads, follow-ups, notes), Website (public inventory site at `/s/<name>` that sends
  leads into the CRM), Lenders (RouteOne / Dealertrack IDs and a credit application built from the deal), Credit checks
  (your provider's pre-qualification link, texted to customers and shown on your site), AI assistants.
- **AI assistants:** `functions/` is an MCP connector. Each assistant gets its own address (`/mcp/<key>`) from the
  AI assistants page. They read everything and save customers, notes and car details; prices, costs, titles,
  marking cars sold and deals go to Approvals first. Every call is logged.
- **Phone backup import:** Settings → pick the phone app's backup .zip/.json.
- **Photos from Dropbox / Google Drive:** Upload photos opens the phone's drives; the desktop Dropbox and Google Drive
  buttons switch on once their public keys are added in `web/js/keys.js`.

### The website's pages inside the phone app

Taxes, Expenses, In-house accounts, Money received, Paperwork check, Window sticker and mirror tags, Lenders, Credit
checks, Team, Approvals, Public website, Website leads, Recently deleted and the fees settings are the website's own pages.
The build copies `web/` into the app; `WebActivity` shows them and `assets/phone/fb.js` takes the place of `web/js/fb.js`,
so they read and save the phone's own records (`Site.java`) and work without the internet. Team, approvals, leads and the
public website need the phone to be connected to the website. A page can open nothing from the internet. A change to one
of these pages reaches both. AI assistants stay on the website.

### Deal forms and print packs

Like DealerCenter's print screen: on a deal, **Print** shows the dealership's print packs (the one that fits the deal
is ticked) and a forms library to pick forms one by one, in order. Everything is filled in from the deal, the car,
the buyer, the co-buyer and the dealership; signature lines stay blank.

- Official forms (state, IRS, FTC, OCCC, Social Security, Harris and Hidalgo counties, Parks and Wildlife) are the real forms, with the
  deal's details written on them. The website prints them over a picture of each page and the phone app writes on the PDF;
  both read the same list, made by `tools/forms/build.py`. To update one: download the new PDF from its agency, run
  `python3 tools/forms/build.py import NEW.pdf`, name its boxes in `tools/forms/official.json`, then run
  `python3 tools/forms/build.py`.
- Everything filled in prints in one font and one size, 10 point and never bold, on the website and the phone
  (`FILL` in `web/js/forms.js`, `OfficialForms.SIZE` in the app). A long name keeps the height and its letters sit closer.
- Starting packs follow Adam Sports Car's DealerCenter packs (cash, with trade-in, finance, BHPH, basic, wholesale).
  Owners change them in Settings → Print packs.
- New deals start with the Texas fee lines (title, registration, plate transfer, inspection) from Settings, plus
  sales tax and the optional vehicle inventory tax (VIT).

### The dealership's own PDFs on a deal

The cash packs hold three spots for papers the dealership prints somewhere else for that deal: the bill of sale, the odometer disclosure and the purchase agreement. Each file is kept exactly as it was added and prints page for page in its place. Dealer Desk has no wording of its own in those spots, and says which are still empty. The files are private: in the database they are records beside the car photos that only the dealership's people can read (`web/js/papers.js`), on the phone they are in the app's own storage (`Papers.java`). Never add a real one to this repository: `tools/webtest/pdf/` has made-up examples for the tests. A file can be up to 5 MB and 20 pages.

### Put it online (one time)
Live at https://dealer-desk-app.web.app (Firebase project `dealer-desk-app`, free Spark plan).
1. In the Firebase console make a project, register a web app, turn on Authentication (Google + Email/Password)
   and Firestore. No Storage needed: car photos are shrunk in the browser and saved in Firestore
   (`dealers/<id>/photos`, public copies in `sites/<slug>/photos`), which the free plan allows.
2. `npm i -g firebase-tools`, sign in (`firebase login`, or Google Cloud application-default credentials),
   then `firebase deploy --only firestore,hosting`.
3. The AI assistant connector (`functions/`) needs the Blaze plan: `cd functions && npm i && cd .. && firebase deploy --only functions`.

### Data safety
- Saves send only the fields that changed, stamped with the server's time (`rev`). If two people change the same field, the second one is asked.
- The site keeps working offline: changes stay on the device and sync later. Signing out clears the device's copy.
- Delete marks a record; owners and managers bring it back from Settings, Recently deleted.
- Owners save a full backup (records, settings, photos) from Settings and can restore it.
- Joining with an invite needs a confirmed email. Google sign-in is always confirmed; a password login gets an email link.
- Every write to cars, customers, deals and notes goes through `web/js/store.js`. The fields that are kept are listed in `web/js/logic.js`.

### Tests
- `cd functions && npm i && npm test` (assistant connector, against an in-memory database)
- `cd tools/webtest && npm i`, then:
  - `npm test`: saved fields, deal and import rules, and a click-through of the site in Node (no browser)
  - `npm run rules`: `firestore.rules` against the Firestore emulator, for two dealerships and every role (needs Java)
  - `npm run emulator`: the site with the real Firebase library against the local emulators (needs Java)
  - `npm run browser`: the click-through in Chromium, with screenshots in `tools/webtest/shots`
- Rebuild the bundled Firebase library: `cd tools/vendor && npm ci && npm run build`

### Releasing the website and the database rules
Publish the website first, then `firestore.rules`: the new rules refuse saves from the older site, which doesn't send the server's time.
Until the new rules are published the new site works, but the old access gaps stay open.
