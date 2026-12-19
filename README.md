# Dealer Desk

An Android app for running a small used-car lot, modeled on what DealerCenter shows on its dashboard:
deals (pending, contracts in transit), inventory (active cars, cars needing attention, missing titles)
and customers (follow-ups due, open leads).

Everything stays on the phone. The only network call is the free NHTSA VIN decoder; scanning a VIN or
driver license barcode happens on the phone. Back up from Settings (JSON file you keep), and export CSV.

## Install
Download `DealerDesk.apk` from the repo's **latest** release on the phone, open it and allow the install.

## Build
GitHub Actions builds every push to main: unit tests, signed release APK, then an emulator click-through
(`tools/ui_test.py`). Results (screenshots + report) go to the `test-results` branch; the APK is posted to
the `latest` release only when the emulator test passes.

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

### Put it online (one time)
1. In the Firebase console make a project, turn on Authentication (Google + Email/Password), Firestore and Storage,
   and switch it to the Blaze plan (needed for the assistant connector; small use stays in the free tier).
2. `npm i -g firebase-tools && firebase login`, put the project id in `.firebaserc`, then
   `cd functions && npm i && cd .. && firebase deploy`.

### Tests
- `cd functions && npm test` (assistant connector, against an in-memory database)
- `node tools/webtest/run.js` (clicks through the whole website with an in-memory Firebase; screenshots in `tools/webtest/shots`)
- Rebuild the bundled Firebase library: `cd tools/vendor && npm i && npm run build`
