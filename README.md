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
(`tools/ui_test.py`). Results (screenshots + report) go to the `test-results` branch; the APK is posted to
the `latest` release only when the emulator test passes.

Unit tests that share records with the website need the Firestore emulator jar and Node:
`gradle :app:testReleaseUnitTest -Pemu=/path/to/cloud-firestore-emulator.jar` (sharing tests are skipped without it).

## Libraries
- Google ML Kit (on-device barcode scanning and text recognition, free) with CameraX for VIN barcodes, the printed VIN and PDF417 license scanning.
- NHTSA vPIC (free US government API) for VIN details.
- Deal math ported from In-House Finance.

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

### Deal forms and print packs

Like DealerCenter's print screen: on a deal, **Print** shows the dealership's print packs (the one that fits the deal
is ticked) and a forms library to pick forms one by one, in order. Everything is filled in from the deal, the car,
the buyer, the co-buyer and the dealership; signature lines stay blank.

- Official forms are the real PDFs, filled in on top of a picture of each page: Form 130-U, VTR-271 power of
  attorney (buyer, co-buyer, trade-in), VTR-346 transfer notification (sold car, trade-in), VTR-264 repossessed
  vehicle affidavit, VTR-61 rebuilt vehicle statement and the FTC Buyers Guide. To add or update one, put the PDF
  in `tools/forms/pdf/`, list its boxes in `tools/forms/official.json` and run `python3 tools/forms/build.py`.
- Starting packs follow Adam Sports Car's DealerCenter packs (cash, with trade-in, finance, BHPH, basic, wholesale).
  Owners change them in Settings → Print packs.
- New deals start with the Texas fee lines (title, registration, plate transfer, inspection) from Settings, plus
  sales tax and the optional vehicle inventory tax (VIT).

### Put it online (one time)
Live at https://dealer-desk-app.web.app (Firebase project `dealer-desk-app`, free Spark plan).
1. In the Firebase console make a project, register a web app, turn on Authentication (Google + Email/Password)
   and Firestore. No Storage needed: car photos are shrunk in the browser and saved in Firestore
   (`dealers/<id>/photos`, public copies in `sites/<slug>/photos`), which the free plan allows.
2. `npm i -g firebase-tools`, sign in (`firebase login`, or Google Cloud application-default credentials),
   then `firebase deploy --only firestore,hosting`.
3. The AI assistant connector (`functions/`) needs the Blaze plan: `cd functions && npm i && cd .. && firebase deploy --only functions`.

### Tests
- `cd functions && npm test` (assistant connector, against an in-memory database)
- `node tools/webtest/run.js` (clicks through the whole website with an in-memory Firebase; screenshots in `tools/webtest/shots`)
- Rebuild the bundled Firebase library: `cd tools/vendor && npm i && npm run build`
