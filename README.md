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
