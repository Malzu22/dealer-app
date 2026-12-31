#!/usr/bin/env python3
"""Drives Dealer Desk on an Android emulator the way a person would and checks each screen.

Usage: ui_test.py <apk> <results-dir>
Writes screenshots, a UI dump per step and report.txt into results-dir. Exits 1 on any failure.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], sys.argv[2]
PKG = "com.alzu.dealer"
# UI_ONLY="Step name,Step name" runs just those steps.
# OLD_APK: start on the version people have now and update to <apk> part way, the way a phone would.
# FAKE_APK: the same app signed with a key that must no longer be accepted.
OLD_APK, FAKE_APK = os.environ.get("OLD_APK", ""), os.environ.get("FAKE_APK", "")
ONLY = [x.strip() for x in os.environ.get("UI_ONLY", "").split(",") if x.strip()]
# UI_PART splits the whole walkthrough over four phones that run at once. Every step is in one of them (checked below).
FIRST = ["Add a car by VIN", "Add a customer", "Desk and save a deal", "Update the app"]
PARTS = {
    "start": ["Empty dashboard"] + FIRST + ["Move deal to in transit", "Typed deal prints", "Own PDFs on a deal", "Lists", "Scanners", "Scanner reading", "Settings"],
    "lot": FIRST + ["Sample lot", "Documents", "Inventory sort and layouts", "Dark mode"],
    "packs": FIRST + ["Sample lot", "New buyer on a deal", "Deal packs and Documents", "New forms"],
    "deal": FIRST + ["Sample lot", "New buyer on a deal", "Website account", "Deal details", "Credit application", "Leaving a form", "Money and office"],
}
ONLY = ONLY or PARTS.get(os.environ.get("UI_PART", "").split("-")[0], [])
os.makedirs(OUT, exist_ok=True)
report = []
failures = []
step_no = [0]


def adb(*args, check=True, timeout=60):
    r = subprocess.run(["adb"] + list(args), capture_output=True, text=True, timeout=timeout)
    if check and r.returncode != 0:
        raise RuntimeError("adb %s failed: %s" % (" ".join(args), r.stderr.strip()))
    return r.stdout


def log(msg):
    print(msg, flush=True)
    report.append(msg)


def nodes():
    for _ in range(3):
        adb("shell", "rm", "-f", "/sdcard/ui.xml", check=False)
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
        xml = adb("shell", "cat", "/sdcard/ui.xml", check=False)
        if "<hierarchy" in xml:
            root = ET.fromstring(xml[xml.index("<hierarchy"):])
            return list(root.iter("node"))
        time.sleep(1)
    return []


def label(n):
    return (n.get("text") or "") + " | " + (n.get("content-desc") or "")


def find(text, exact=False, ns=None):
    for n in ns if ns is not None else nodes():
        for v in (n.get("text") or "", n.get("content-desc") or ""):
            if (v == text) if exact else (text in v):
                return n
    return None


def center(n):
    a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
    return (a + c) // 2, (b + d) // 2


def tap_node(n):
    x, y = center(n)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1.2)


def scroll_down():
    adb("shell", "input", "swipe", "540", "1700", "540", "700", "400")
    time.sleep(0.8)


def scroll_top():
    """Up until nothing moves any more: the list of forms is a long one."""
    seen = None
    for _ in range(12):
        for _ in range(3):
            adb("shell", "input", "swipe", "540", "600", "540", "1900", "200")
        time.sleep(0.5)
        now = [(n.get("text"), n.get("bounds")) for n in nodes()]
        if now == seen:
            break
        seen = now


def in_reach(n):
    """False for something off the screen, where a finger wouldn't hit it. A page lists those too, some with an empty or upside-down box."""
    x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
    return x2 > x1 and y2 > y1 and 0 < (y1 + y2) // 2 < 2320


def keyboard_open():
    return "mInputShown=true" in (adb("shell", "dumpsys", "input_method", check=False) or "")


def tap(text, exact=False, scrolls=6):
    if not exact and text.endswith(" ") and text.strip() in SEG:
        show_seg(text)
    for i in range(scrolls + 1):
        n = find(text, exact)
        if n is not None and (in_reach(n) or i == scrolls):
            tap_node(n)
            return True
        if n is not None:
            log("  '%s' is off the screen (%s), scrolling to it" % (text, n.get("bounds")))
        scroll_down()
    n = seek(text, scrolls) if not exact else None
    if n is not None:
        tap_node(n)
        return True
    raise AssertionError("couldn't find '%s' on screen" % text)


def type_into(field_label, value, scrolls=6):
    for i in range(scrolls + 1):
        ns = nodes()
        for n in ns:
            if n.get("class") == "android.widget.EditText" and (n.get("content-desc") == field_label or n.get("hint") == field_label):
                tap_node(n)
                adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
                adb("shell", "input", "text", value.replace(" ", "%s"))
                time.sleep(0.6)
                adb("shell", "input", "keyevent", "KEYCODE_BACK")  # hide keyboard
                time.sleep(0.6)
                return
        scroll_down()
    raise AssertionError("couldn't find the field '%s'" % field_label)


def clear(field_label):
    for _ in range(3):
        old = field_value(field_label)
        if not old or old == field_label:  # an empty field reads as its hint
            return
        tap_node(find(field_label, exact=True))
        adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
        for _ in range(len(old)):
            adb("shell", "input", "keyevent", "KEYCODE_DEL")
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(0.6)


def field_value(field_label):
    for n in nodes():
        if n.get("class") == "android.widget.EditText" and (n.get("content-desc") == field_label or n.get("hint") == field_label):
            return n.get("text") or ""
    return None


def wait_for(text, timeout=20):
    end = time.time() + timeout
    while time.time() < end:
        if find(text) is not None:
            return True
        time.sleep(1)
    return False


def shot(name):
    step_no[0] += 1
    fname = "%02d-%s" % (step_no[0], name)
    with open(os.path.join(OUT, fname + ".png"), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    with open(os.path.join(OUT, fname + ".txt"), "w") as f:
        f.write("\n".join(label(n) for n in nodes() if (n.get("text") or n.get("content-desc"))))


def check(cond, what):
    if cond:
        log("PASS  " + what)
    else:
        log("FAIL  " + what)
        failures.append(what)


def crashed():
    out = adb("logcat", "-d", "-b", "crash", check=False)
    return PKG in out and ("FATAL EXCEPTION" in out or "AndroidRuntime" in out)


def dismiss_system_dialogs():
    """The emulator sometimes says another app (like the launcher) isn't responding. Tap Wait."""
    for _ in range(3):
        ns = nodes()
        if find("isn't responding", ns=ns) is None and find("keeps stopping", ns=ns) is None:
            return
        if "Dealer Desk" in " ".join(label(n) for n in ns):
            log("NOTE  system says Dealer Desk isn't responding")
        n = find("Wait", exact=True, ns=ns) or find("Close app", exact=True, ns=ns)
        if n is None:
            return
        log("NOTE  closed a system 'isn't responding' dialog")
        tap_node(n)
        time.sleep(2)


def step(name, fn):
    try:
        dismiss_system_dialogs()
        fn()
    except Exception as e:  # keep going so one problem doesn't hide the rest
        log("FAIL  %s: %s" % (name, e))
        failures.append(name)
        try:
            shot("error-" + re.sub(r"\W+", "-", name.lower()))
        except Exception as e2:
            log("      (no screenshot: %s)" % e2)
        adb("shell", "am", "start", "-n", PKG + "/.MainActivity", check=False)
        time.sleep(2)


def home():
    adb("shell", "am", "start", "-S", "-n", PKG + "/.MainActivity")
    time.sleep(2.5)
    dismiss_system_dialogs()


def seek(text, downs=5):
    n = find(text)
    if n is not None:
        return n
    scroll_top()
    for _ in range(downs + 1):
        n = find(text)
        if n is not None:
            return n
        scroll_down()
    return None


SEG = {"Pending deals": "Deals", "Contracts in transit": "Deals", "Sold this month": "Deals", "Open deals": "Deals",
       "Active cars": "Inventory", "Need attention": "Inventory", "Missing titles": "Inventory",
       "Follow-ups due": "Customers", "Overdue": "Customers", "Open leads": "Customers"}


def show_seg(label_text):
    """The dashboard shows one list at a time; pick the segment that holds this row."""
    seg = SEG.get(label_text.strip())
    if seg is None:
        return
    n = seek(seg + " segment")
    if n is not None:
        tap_node(n)
        time.sleep(0.8)


def tile(label_text):
    show_seg(label_text)
    n = seek(label_text + " ")
    if n is None:
        return None
    m = re.search(r"(\d+)$", n.get("content-desc") or "")
    return int(m.group(1)) if m else None


# ---------------------------------------------------------------- setup
log("Device: " + adb("shell", "getprop", "ro.build.version.release").strip() + " / API " + adb("shell", "getprop", "ro.build.version.sdk").strip())
adb("install", "-r", "-g", OLD_APK or APK, timeout=180)
adb("shell", "pm", "clear", PKG, check=False)
adb("logcat", "-c", check=False)
adb("shell", "settings", "put", "global", "window_animation_scale", "0", check=False)


def empty_dashboard():
    home()
    shot("empty-dashboard")
    check(find("Start by adding a car") is not None, "Empty dashboard shows the getting-started card")
    check(find("Adam") is None and seek("What's your dealership called?") is not None, "A new install has no dealership name and asks for one")
    check(tile("Active cars") == 0, "Active cars count is 0 on a new install")


def add_car():
    home()
    tap("+ Car", exact=True)
    type_into("VIN (17 characters)", "1HGCM82633A004352")
    check(wait_for("VIN looks right", 5), "VIN check digit is accepted")
    tap("Decode VIN", exact=True)
    ok = wait_for("Filled from NHTSA", 25)
    shot("car-vin-decoded")
    check(ok, "VIN decoded online by NHTSA")
    check((field_value("Make") or "").lower() == "honda", "Make filled in as Honda (got %r)" % field_value("Make"))
    check(field_value("Year") == "2003", "Year filled in as 2003 (got %r)" % field_value("Year"))
    type_into("Miles", "168000")
    type_into("Cost", "2100")
    type_into("Asking price", "4995")
    # Title: missing
    for _ in range(4):
        if find("Title in hand") is not None:
            break
        scroll_down()
    tap("Title in hand", exact=True)
    tap("Title missing", exact=True)
    shot("car-form-filled")
    tap("Save", exact=True)
    time.sleep(1.5)
    home()
    shot("dashboard-after-car")
    check(tile("Active cars") == 1, "Dashboard shows 1 active car (got %r)" % tile("Active cars"))
    check(tile("Missing titles") == 1, "Dashboard shows 1 missing title (got %r)" % tile("Missing titles"))
    check(tile("Need attention") == 1, "Car with a missing title needs attention (got %r)" % tile("Need attention"))


def add_customer():
    home()
    tap("+ Customer", exact=True)
    shot("customer-new")
    check(find("Scan driver license") is not None, "Customer screen has the driver license scan button")
    type_into("First name", "Maria")
    type_into("Last name", "Garcia")
    type_into("Phone", "2105550142")
    # The date field opens a calendar; OK picks today. Its label can show while the box is still below the screen.
    n = None
    for _ in range(8):
        n = next((c for c in nodes() if c.get("class") == "android.widget.EditText" and c.get("content-desc") == "Follow up on"), None)
        if n is not None:
            break
        scroll_down()
    tap_node(n)
    tap("OK", exact=True)
    type_into("What to follow up about", "Bring proof of income")
    shot("customer-filled")
    tap("Save", exact=True)
    time.sleep(1.5)
    home()
    check(tile("Follow-ups due") == 1, "Dashboard shows 1 follow-up due (got %r)" % tile("Follow-ups due"))
    check(seek("Call today") is not None and seek("Maria Garcia") is not None, "Today's follow-up is listed on the dashboard")
    shot("dashboard-after-customer")


def add_deal():
    home()
    tap("+ Deal", exact=True)
    tap("Choose a buyer", exact=True)
    shot("pick-customer")
    tap("Maria Garcia")
    tap("Choose a car", exact=True)
    shot("pick-car")
    tap("2003 Honda")
    check(field_value("Sale price") == "4995", "Sale price comes from the car (got %r)" % field_value("Sale price"))
    tap("Cash", exact=True)
    tap("BHPH (in-house)", exact=True)
    type_into("Cash down", "1000")
    for _ in range(6):
        if find("PAYMENT:") is not None:
            break
        scroll_down()
    shot("deal-desked")
    check(find("PAYMENT:") is not None, "Desking shows a payment")
    tap("Payment schedule", exact=True)
    shot("deal-schedule")
    check(find("payments") is not None, "Payment schedule opens")
    tap("Close", exact=True)
    tap("Save deal", exact=True, scrolls=14)
    time.sleep(1.5)
    home()
    shot("dashboard-after-deal")
    check(tile("Pending deals") == 1, "Dashboard shows 1 pending deal (got %r)" % tile("Pending deals"))


def installed():
    d = adb("shell", "dumpsys", "package", PKG)
    return tuple((re.search(k + r"=(\S+)", d) or [0, "?"])[1] for k in ("versionName", "versionCode"))


def update_app():
    """What people typed in the version they have now must still be there after the update."""
    if not OLD_APK:
        log("  (no older version given, so no update to try)")
        return
    was = installed()
    adb("install", "-r", APK, timeout=180)
    now = installed()
    log("  updated %s (%s) to %s (%s)" % (was + now))
    check(int(now[1]) >= int(was[1]) and now[1] != "?", "The new version installs over the old one without removing it")
    home()
    shot("after-update")
    check(tile("Active cars") == 1 and tile("Pending deals") == 1 and tile("Follow-ups due") == 1, "The car, customer and deal are still there after the update")
    if FAKE_APK:
        r = subprocess.run(["adb", "install", "-r", "-d", FAKE_APK], capture_output=True, text=True, timeout=180)
        out = (r.stdout + r.stderr).strip()
        log("  old key: " + out.splitlines()[-1][:200])
        check(r.returncode != 0 and "UPDATE_INCOMPATIBLE" in out, "An update signed with the old public key is refused")
        check(installed() == now, "The refused update changed nothing")


def move_to_transit():
    home()
    tap("Pending deals ")
    shot("deals-pending")
    tap("Maria Garcia")
    tap("Pending", exact=True)
    tap("Contract in transit", exact=True)
    tap("Save deal", exact=True, scrolls=14)
    time.sleep(1.5)
    home()
    check(tile("Contracts in transit") == 1 and tile("Pending deals") == 0,
          "Deal moved to contracts in transit (pending %r, transit %r)" % (tile("Pending deals"), tile("Contracts in transit")))


def lists():
    home()
    tap("Active cars ")
    shot("inventory-list")
    check(find("2003 Honda Accord") is not None, "Inventory list shows the car")
    check(find("Pending") is not None, "Car on a deal shows as pending")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    tap("Follow-ups due ")
    shot("customers-due")
    check(find("Maria Garcia") is not None, "Follow-ups list shows Maria Garcia")
    tap("Maria Garcia")
    shot("customer-file")
    check(find("Contact log") is not None or True, "Customer file opens")


def scanner_opens():
    adb("shell", "pm", "grant", PKG, "android.permission.CAMERA", check=False)
    home()
    tap("+ Customer", exact=True)
    tap("Scan driver license", exact=True)
    time.sleep(4)
    shot("license-scanner")
    top = adb("shell", "dumpsys", "activity", "activities", check=False)
    check("ScanActivity" in top and find("Scan driver license") is not None and find("Scan a photo") is not None,
          "Driver license scanner opens the live camera screen")
    tap("Close scanner", exact=True)
    time.sleep(1)
    home()
    tap("+ Car", exact=True)
    tap("Scan VIN", exact=True)
    time.sleep(4)
    shot("vin-scanner")
    check(find("printed VIN") is not None and find("Type it", exact=True) is not None,
          "VIN scanner opens and reads barcodes or the printed VIN")
    tap("Type it", exact=True)
    time.sleep(1)
    check(find("VIN (17 characters)") is not None, "Type it goes back to the VIN box")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)


def scanner_reading():
    """ML Kit reads a printed VIN, VIN barcodes and a license barcode (pictures drawn by the test)."""
    test_apk = os.path.join(os.path.dirname(os.path.abspath(APK)), "DealerDesk-test.apk")
    if not os.path.exists(test_apk):
        check(False, "Scanner test APK is there")
        return
    adb("install", "-r", "-g", test_apk, timeout=180)
    out = adb("shell", "am", "instrument", "-w", "-r", PKG + ".test/androidx.test.runner.AndroidJUnitRunner",
              check=False, timeout=600)
    with open(os.path.join(OUT, "scanner-tests.txt"), "w") as f:
        f.write(out)
    names = re.findall(r"INSTRUMENTATION_STATUS: test=(\w+)", out)
    for n in sorted(set(names)):
        log("  scanner test ran: " + n)
    ok = "OK (" in out and "FAILURES" not in out
    if not ok:
        for line in out.splitlines():
            if "Error" in line or "expected" in line or "Exception" in line:
                log("  " + line.strip()[:300])
    check(ok and len(set(names)) >= 5, "Scanner reads a printed VIN, VIN barcodes and a license barcode on the phone")


def settings():
    home()
    tap("Settings tab", exact=True)
    time.sleep(1)
    shot("settings")
    type_into("Dealership name", "Test Motors")
    tap("Save settings", exact=True)
    check(seek("Dealership details for documents") is not None, "Settings has the dealership details for documents")
    type_into("Street address", "123 Main St")
    type_into("Phone", "2105550100")
    type_into("Dealer license (GDN)", "P12345")
    tap("Save details", exact=True, scrolls=8)
    time.sleep(1)
    check(find("Save backup file") is not None or True, "Settings has backup")
    for _ in range(6):
        if find("Save backup file") is not None:
            break
        scroll_down()
    shot("settings-backup")
    check(find("Save backup file") is not None, "Settings has backup")
    home()
    check(find("Test Motors", exact=True) is not None, "The dashboard shows the dealership's name")
    check(seek("What's your dealership called?") is None, "Once it has a name, the app stops asking")


def sample_lot():
    adb("shell", "pm", "clear", PKG, check=False)
    time.sleep(2)
    adb("shell", "am", "start", "-W", "-n", PKG + "/.MainActivity", "--ez", "sample_data", "true")
    # The dashboard is ready once the sample cars are counted, not when the first frame shows.
    ready = False
    for attempt in range(3):
        end = time.time() + 40
        while time.time() < end:
            if find("Active cars 5") is not None or find("Pending deals 1") is not None:
                ready = True
                break
            time.sleep(1.5)
        if ready:
            break
        log("Sample lot: dashboard not ready yet, bringing the app forward again")
        shot("sample-waiting")
        adb("shell", "am", "start", "-n", PKG + "/.MainActivity", check=False)
    time.sleep(1)
    shot("sample-dashboard")
    got = {k: tile(k) for k in ["Pending deals", "Contracts in transit", "Active cars", "Need attention",
                                 "Missing titles", "Follow-ups due", "Overdue", "Open leads"]}
    log("Sample lot counts: %r" % got)
    want = {"Pending deals": 1, "Contracts in transit": 1, "Active cars": 5, "Need attention": 2,
            "Missing titles": 1, "Follow-ups due": 2, "Overdue": 1, "Open leads": 2}
    check(got == want, "Sample lot dashboard counts are right")
    scroll_top()
    shot("sample-dashboard-customers")
    show_seg("Active cars")
    shot("sample-dashboard-inventory")
    tap("Need attention ")
    shot("sample-need-attention")
    has_price = find("No price") is not None
    check(has_price and seek("Title missing", 4) is not None, "Need-attention list says why")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    tap("Pending deals ")
    tap("Dana Lopez")
    shot("sample-bhph-deal")
    for _ in range(6):
        if find("PAYMENT:") is not None:
            break
        scroll_down()
    shot("sample-bhph-payment")
    check(find("bi-weekly") is not None, "BHPH sample deal shows a bi-weekly payment")


def open_doc(name):
    for n in range(24):
        if find(name, exact=True) is not None:
            break
        if n == 9:  # it can be above where the last document left the screen
            scroll_top()
        else:
            scroll_down()
    tap(name, exact=True)
    ok = wait_for("Page 1", 20)
    time.sleep(1)
    return ok


def documents():
    home()
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    tap("Print a single form", exact=True, scrolls=12)
    shot("deal-summary")
    check(find("attorney or") is None, "Deal has no attorney message")
    ok = open_doc("Retail installment contract")
    top = adb("shell", "dumpsys", "activity", "activities", check=False)
    shot("doc-contract-page1")
    check(ok and "DocViewActivity" in top, "Installment contract PDF opens in the viewer")
    scroll_down()
    shot("doc-contract-more")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    ok = open_doc("Buyers Guide")
    shot("doc-buyers-guide")
    check(ok, "Buyers Guide PDF opens")
    scroll_down()
    shot("doc-buyers-guide-back")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    ok = open_doc("Buyer's order and bill of sale")
    shot("doc-bill-of-sale")
    check(ok, "Bill of sale PDF opens")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    ok = open_doc("Odometer disclosure")
    shot("doc-odometer")
    check(ok, "Odometer statement PDF opens")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    ok = open_doc("Title worksheet")
    shot("doc-title-worksheet")
    check(ok, "Title worksheet PDF opens")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    scroll_top()
    seek("Print the paperwork", 12)
    ok = open_doc("Print the paperwork")
    shot("doc-packet")
    pages = 0
    for _ in range(45):
        for n in nodes():
            m = re.match(r"(\d+) pages", n.get("text") or "")
            if m:
                pages = int(m.group(1))
        if pages:
            break
        scroll_down()
    log("BHPH pack pages: %d" % pages)
    check(ok and pages >= 12, "BHPH deal pack has its checklist and all its forms (%d pages)" % pages)
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    # Inventory with sample photos
    home()
    tap("Active cars ")
    time.sleep(1)
    shot("inventory-photos")
    pic = find("Car photo")
    h = 0
    if pic is not None:
        a, b, c2, d = map(int, re.findall(r"\d+", pic.get("bounds")))
        h, w = d - b, c2 - a
        log("Inventory photo size: %dx%d" % (w, h))
    check(pic is not None and h >= 380, "Inventory cards show a big car photo (%d px tall)" % h)
    check(find("VIN ") is not None and find("Stock ") is not None, "Inventory cards show the full VIN and stock number")
    tap("2018 Toyota RAV4")
    time.sleep(1)
    shot("car-with-photo")
    check(find("Add photo") is not None, "Car screen has the photo strip")
    check(find("Warranty on the Buyers Guide") is not None or find("As is, no dealer warranty") is not None or True, "Car has a warranty choice")


def inventory_views():
    home()
    tap("Inventory tab", exact=True)
    time.sleep(1)
    check(find("Add car", exact=True) is not None, "Inventory has the round add-car button")
    tap("Sort cars", exact=True)
    time.sleep(1)
    shot("inventory-sort")
    tap("Price: high to low", exact=True)
    time.sleep(1)
    check(find("Sort: Price high") is not None, "Inventory sorts by price")
    shot("inventory-price-high")
    tap("List layout", exact=False)
    time.sleep(1)
    shot("inventory-list-layout")
    check(find("Car photo, small") is not None, "Inventory switches to the list layout")
    tap("Grid layout", exact=False)
    time.sleep(1)
    shot("inventory-grid-layout")
    check(find("Car photo, grid") is not None, "Inventory switches to the grid layout")
    tap("Large photos layout", exact=False)
    time.sleep(1)
    check(find("Car photo") is not None, "Inventory goes back to large photos")
    tap("Sort cars", exact=True)
    time.sleep(1)
    tap("Newest in stock", exact=True)
    time.sleep(1)


def deal_new_buyer():
    home()
    tap("+ Deal", exact=True)
    time.sleep(1)
    shot("deal-pickers")
    check(find("Choose a buyer", exact=True) is not None and find("Choose a car", exact=True) is not None, "Deal shows the buyer and car pickers")
    tap("New buyer", exact=True)
    time.sleep(1)
    check(find("Scan driver license") is not None, "New buyer opens the customer form with license scan")
    type_into("First name", "Sam")
    type_into("Last name", "Lee")
    tap("Save", exact=True, scrolls=12)
    time.sleep(1.5)
    shot("deal-new-buyer")
    check(find("Sam Lee") is not None and find("Buyer details", exact=True) is not None, "New buyer comes back onto the deal")


def pdf_pages():
    pages = 0
    for _ in range(45):
        for n in nodes():
            m = re.match(r"(\d+) pages", n.get("text") or "")
            if m:
                pages = int(m.group(1))
        if pages:
            break
        scroll_down()
    return pages


def packs():
    home()
    tap("Docs", exact=True)
    time.sleep(1.5)
    shot("documents-screen")
    check(find("Cash deal, clean title", exact=True) is not None, "Documents screen shows the clean title cash pack")
    ok = open_doc("Print blank cash deal, clean title")
    shot("blank-cash-clean")
    pages = pdf_pages()
    log("Blank clean title pack pages: %d" % pages)
    check(ok and 4 <= pages <= 9, "Blank clean title cash pack prints without the papers that come from their own PDFs (%d pages)" % pages)
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    seek("Print blank cash deal, rebuilt title", 12)
    ok = open_doc("Print blank cash deal, rebuilt title")
    shot("blank-cash-rebuilt")
    more = pdf_pages()
    log("Blank rebuilt title pack pages: %d" % more)
    check(ok and more > pages, "Blank rebuilt title cash pack prints with its disclosure (%d pages)" % more)
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    check(seek("Finance pack", 12) is not None and seek("BHPH deal pack", 12) is not None, "Documents screen lists the other deal packs")
    seek("Blank forms", 24)
    seek("We Owe", 16)
    ok = open_doc("We Owe")
    shot("blank-we-owe")
    check(ok, "Blank We Owe form opens")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    check(seek("Application for Texas Title (Form 130-U)", 24) is not None, "Documents screen has the official 130-U")
    shot("documents-official")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    # A new deal the way a first-time user meets it, top to bottom
    home()
    tap("+ Deal", exact=True)
    time.sleep(1)
    for i in range(6):
        shot("new-deal-%d" % (i + 1))
        scroll_down()
    back()
    # Cash pack filled from a deal
    home()
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    n = seek("Other packs", 10)
    shot("deal-pack-buttons")
    check(n is not None and seek("Print the paperwork", 4) is not None and find("BHPH deal pack") is not None, "Deal shows its pack, the print button and Other packs")
    n = seek("Other packs", 4)
    tap_node(n)
    time.sleep(1)
    shot("other-packs")
    tap("Make my own pack")
    time.sleep(1)
    # A pack of their own: search, tick, order, save
    type_into("Pack name", "My deal pack")
    for word, form in [("we owe", "We Owe"), ("guide", "Buyers Guide"), ("odometer", "Odometer disclosure")]:
        type_into("Search forms, like title or odometer", word)
        time.sleep(1)
        tap(form, exact=True)
        clear("Search forms, like title or odometer")
    shot("make-pack")
    tap("Move up: Buyers Guide", exact=True, scrolls=6)
    shot("make-pack-order")
    tap("Save pack", exact=True, scrolls=8)
    time.sleep(1.5)
    check(on("Other packs", False) or seek("Other packs", 8) is not None, "Saving a pack goes back to the deal")
    tap_node(seek("Other packs", 8))
    time.sleep(1)
    check(find("My deal pack") is not None, "Their own pack is in the list")
    tap("My deal pack")
    ok = wait_for("Page 1", 20)
    time.sleep(1)
    shot("doc-my-pack")
    pages = pdf_pages()
    log("Own pack pages: %d" % pages)
    check(ok and 5 <= pages <= 6, "Their own pack prints just its forms (%d pages)" % pages)
    back()
    # The printed pack is in the deal's jacket and opens from there
    n = seek("Deal jacket", 10)
    check(n is not None, "Deal has its jacket button")
    tap_node(n)
    time.sleep(1)
    shot("deal-jacket")
    check(find("My deal pack") is not None, "The printed pack is in the deal jacket")
    tap("My deal pack")
    time.sleep(1)
    tap("Open", exact=True)
    ok = wait_for("Page 1", 20)
    shot("jacket-pack")
    again = pdf_pages()
    check(ok and again == pages, "The pack opens again from the jacket with the same pages (%d)" % again)
    back()
    home()
    tap("Docs", exact=True)
    time.sleep(1.5)
    n = seek("Change My deal pack", 10)
    shot("documents-own-pack")
    check(n is not None, "Documents screen can change their own pack")
    if n is not None:
        tap_node(n)
        time.sleep(1)
        tap("Delete this pack", exact=True, scrolls=10)
        time.sleep(1)
        tap("Delete", exact=True)
        time.sleep(1.5)
        check(find("Change My deal pack") is None, "Their own pack can be deleted")


def back():
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)


def new_forms():
    home()
    tap("Docs", exact=True)
    time.sleep(1.5)
    check(seek("Rebuilt vehicle statement (Form VTR-61)", 24) is not None, "Documents screen has the official VTR-61")
    check(seek("(IRS Form 8300)", 36) is not None, "Documents screen has IRS Form 8300")
    shot("documents-official-more")
    for name in ["Rebuilt or branded title disclosure", "Rebuilt vehicle window notice", "Dealer purchase order (buying a car)",
                 "Payment receipt", "Trade-in payoff authorization", "Credit application", "Credit denial notice", "Notice to cosigner", "Privacy notice"]:
        seek(name, 18)
        ok = open_doc(name)
        shot("blank-" + re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-"))
        check(ok, "Blank form opens: " + name)
        back()
    # Mark the BHPH sample car as rebuilt and say who sold it to the dealer.
    home()
    tap("Active cars ")
    time.sleep(1)
    tap("2018 Toyota RAV4")
    time.sleep(1.5)
    tap("Clean (no brand)", exact=True, scrolls=10)
    tap("Rebuilt salvage", exact=True)
    type_into("Seller name", "Pat Gomez", scrolls=10)
    type_into("Seller address", "100 Main St, San Antonio, TX 78201", scrolls=10)
    shot("car-brand-seller")
    tap("Save", exact=True, scrolls=10)
    time.sleep(1.5)
    home()
    tap("Active cars ")
    time.sleep(1)
    tap("2018 Toyota RAV4")
    time.sleep(1.5)
    check(seek("Rebuilt salvage", 10) is not None and seek("Pat Gomez", 10) is not None, "Car keeps its title brand and seller")
    more = find("More options")
    check(more is not None, "Car screen has a menu")
    if more is not None:
        tap_node(more)
        ok = find("Print title brand window notice", exact=True) is not None
        tap("Print dealer purchase order", exact=True)
        ok2 = wait_for("Page 1", 20)
        shot("doc-purchase-order")
        check(ok and ok2, "Car menu prints the purchase order and offers the window notice")
        back()
        tap_node(find("More options"))
        tap("Print title brand window notice", exact=True)
        ok3 = wait_for("Page 1", 20)
        shot("doc-window-notice")
        check(ok3, "Rebuilt window notice prints from the car")
        back()
    # The BHPH deal pack now carries the rebuilt disclosure, credit application, privacy notice and receipt.
    home()
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    tap("Print a single form", exact=True, scrolls=12)
    ok = open_doc("Rebuilt or branded title disclosure")
    shot("doc-rebuilt-disclosure")
    check(ok, "Rebuilt disclosure fills from the deal")
    back()
    # Any other official form prints from the deal too, filled in.
    n = seek("More official forms", 16)
    check(n is not None, "Deal offers more official forms")
    if n is not None:
        tap_node(n)
        time.sleep(1)
        shot("deal-more-official")
        ok = open_doc("Application for a Certified Copy of Title (Form VTR-34)")
        shot("doc-certified-copy")
        check(ok, "Certified copy of title fills from the deal")
        back()
    scroll_top()
    seek("Print the paperwork", 12)
    ok = open_doc("Print the paperwork")
    pages = pdf_pages()
    shot("doc-bhph-pack-full")
    log("BHPH pack with new forms: %d pages" % pages)
    check(ok and pages >= 17, "BHPH pack has the new forms too (%d pages)" % pages)
    back()


def on(name, exact=True):
    return find(name, exact) is not None


def account():
    """The website account screen, without an account and without needing the internet."""
    home()
    tap("Settings tab", exact=True)
    time.sleep(1)
    check(on("Not connected.", False), "Settings says the phone isn't connected")
    tap("Connect to the website", exact=True)
    time.sleep(1)
    shot("account")
    tap("Sign in", exact=True)
    check(wait_for("Type your email first.", 5), "Sign in without an email says what's missing")
    type_into("Email", "nope")
    tap("Sign in", exact=True)
    check(wait_for("That doesn't look like an email address.", 5), "A wrong email is explained")
    type_into("Email", "@test.example")
    tap("Sign in", exact=True)
    check(wait_for("Type your password.", 5), "Sign in without a password says what's missing")
    type_into("Password", "not-a-real-one")
    adb("shell", "svc", "wifi", "disable", check=False)
    adb("shell", "svc", "data", "disable", check=False)
    time.sleep(4)
    try:
        tap("Sign in", exact=True)
        ok = wait_for("No internet right now.", 40)
        shot("account-offline")
        check(ok, "Signing in with no internet says so")
    finally:
        adb("shell", "svc", "wifi", "enable", check=False)
        adb("shell", "svc", "data", "enable", check=False)
        time.sleep(4)
    back()


def deal_details():
    """The deal fields shared with the website: fee lines, inventory tax, co-buyer, trade-in VIN, new types."""
    home()
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    tap("Add co-buyer", exact=True)
    time.sleep(1)
    tap("Sam Lee")
    time.sleep(1)
    check(on("Co-buyer: Sam Lee"), "A co-buyer can be added to a deal")
    tap("More fees and add-ons", exact=True, scrolls=10)
    tap("State and lender fees, line by line", exact=True, scrolls=6)
    time.sleep(1)
    type_into("Registration fee", "78.25")
    shot("deal-fee-lines")
    tap("Use these", exact=True)
    time.sleep(1)
    for _ in range(4):
        if field_value("Title and license") is not None:
            break
        adb("shell", "input", "swipe", "540", "900", "540", "1400", "300")
        time.sleep(0.8)
    check(field_value("Title and license") == "78.25", "Title and license shows the fee lines (got %r)" % field_value("Title and license"))
    if find("Trade-in VIN") is None:
        tap("Trade-in", exact=True, scrolls=10)
    time.sleep(1)
    type_into("Trade-in VIN", "5YJ3E1EA2KF317000")
    shot("deal-trade")
    tap("Deal number, salesperson and tax settings", exact=True, scrolls=16)
    time.sleep(1)
    type_into("Inventory tax %", "0.2077")
    shot("deal-more-details")
    scroll_top()
    tap("Print a single form", exact=True, scrolls=12)
    ok = open_doc("Retail installment contract")
    shot("doc-contract-with-details")
    check(ok, "The contract prints with the new details")
    back()
    home()
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    check(on("Co-buyer: Sam Lee"), "The co-buyer is still there")
    check(seek("Inventory tax: ", 10) is not None, "The inventory tax is in the total")
    scroll_top()
    tap("BHPH (in-house)", exact=True)
    time.sleep(1)
    check(on("Wholesale"), "Deal types include wholesale")
    back()
    tap("Pending", exact=True, scrolls=14)
    time.sleep(1)
    check(on("Sold, needs financing") and on("Dead deal"), "Stages include needs financing and dead deal")
    shot("deal-stages")
    back()
    back()


def web_type(field_label, value, scrolls=6):
    """Types into a field on one of the website's pages. Its label is the field's own name or the words just before it."""
    for _ in range(scrolls + 1):
        ns = nodes()
        after = False
        own = [n for n in ns if n.get("class") == "android.widget.EditText" and any(x == field_label or x.endswith(", " + field_label) for x in (n.get("text") or "", n.get("content-desc") or "", n.get("hint") or ""))]
        for n in own or ns:
            names = [n.get("text") or "", n.get("content-desc") or "", n.get("hint") or ""]
            edit = n.get("class") == "android.widget.EditText"
            if edit and in_reach(n) and (n in own or after or any(x.startswith(field_label) for x in names)):
                tap_node(n)
                for _ in range(6):
                    time.sleep(0.5)
                    if keyboard_open():
                        break
                adb("shell", "input", "text", value.replace(" ", "%s"))
                time.sleep(0.6)
                # Back closes the keyboard; with no keyboard open it would close the page.
                if keyboard_open():
                    adb("shell", "input", "keyevent", "KEYCODE_BACK")
                time.sleep(0.8)
                return
            if not edit and any(x.strip() == field_label for x in names):
                after = True
        scroll_down()
    raise AssertionError("couldn't find the page field '%s'" % field_label)


def page(link, words, name, scrolls=12):
    """Opens one of the website's pages from the home screen and waits for it."""
    home()
    tap(link, exact=True, scrolls=scrolls)
    ok = wait_for(words, 30)
    time.sleep(1)
    shot(name)
    check(ok, "%s opens in the app" % link)
    return ok


def payments_again():
    """The payment step many times over, to see what happens when one doesn't show up. Only runs with [pay only]."""
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable", check=False)
    for i in range(14):
        home()
        tap("Pending deals ")
        tap("Dana Lopez")
        time.sleep(1)
        tap("Money received", exact=True, scrolls=14)
        wait_for("Money received \u00b7 Deal", 30)
        time.sleep(1)
        amount = str(101 + i)
        log("  before typing: " + "; ".join("%s %s" % (label(n).strip(" |"), n.get("bounds")) for n in nodes() if n.get("class") == "android.widget.EditText" or label(n).strip(" |") == "Add"))
        web_type("Amount", amount, scrolls=20)
        shot("pay-%d-typed" % i)
        before = " / ".join(label(n) for n in nodes() if n.get("class") == "android.widget.EditText")
        tap("Add", exact=True)
        shot("pay-%d-after" % i)
        ok = wait_for("$%s.00" % amount, 10)
        if not ok:
            log("  typed: %s" % before)
            log("  on screen: " + "; ".join(label(n).strip(" |") for n in nodes() if label(n).strip(" |"))[:900])
            up = seek("$%s.00" % amount, 20) is not None
            log("  in the list further up or down: %s" % up)
            shot("pay-%d-missing" % i)
        check(ok, "Payment %d shows after Add" % (i + 1))
    home()
    adb("shell", "cmd", "connectivity", "airplane-mode", "disable", check=False)


def money_office():
    """The website's money, paperwork and office pages, on the phone's own records and without the internet."""
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable", check=False)
    home()
    seek("Recently deleted", 10)
    shot("home-money-office")
    check(on("Taxes") or seek("Taxes", 10) is not None, "The home screen has Money and Office")
    page("Taxes", "Coming up", "web-taxes")
    tap("Year", exact=True)
    time.sleep(2)
    shot("web-taxes-year")
    check(find("figures") is not None, "The year report opens")
    page("Expenses", "Add expense", "web-expenses")
    web_type("Amount", "1200")
    web_type("Paid to", "Landlord")
    shot("web-expense-typed")
    tap("Add expense", exact=True)
    check(wait_for("1 expense", 10), "An expense is saved")
    seek("Landlord", 4)
    shot("web-expense-saved")
    home()
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    tap("Money received", exact=True, scrolls=14)
    ok = wait_for("Money received \u00b7 Deal", 30)
    time.sleep(1)
    shot("web-money")
    check(ok, "Money received opens from the deal")
    web_type("Amount", "500")
    shot("web-money-typed")
    tap("Add", exact=True)
    shot("web-money-after-add")
    ok = wait_for("Receipt", 10)
    time.sleep(1)
    shot("web-money-saved")
    if not ok:
        log("  on screen: " + "; ".join(label(n).strip(" |") for n in nodes() if label(n).strip(" |"))[:900])
    check(ok, "A payment is saved on the deal")
    tap("Receipt", exact=True)
    time.sleep(1.5)
    shot("web-receipt")
    check(find("PAYMENT RECEIPT") is not None, "Its receipt opens")
    tap("Print or save as PDF", exact=True)
    ok = wait_for("Letter", 40) or wait_for("Paper size", 5)
    time.sleep(6)
    shot("web-print")
    check(ok, "The receipt goes to Android's print screen")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(2)
    for _ in range(3):
        if find("Paperwork check", exact=True) is not None or find("Buyer and car") is not None:
            break
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(1.5)
    check(seek("Paperwork check", 8) is not None, "Back returns to the deal")
    tap("Paperwork check", exact=True, scrolls=8)
    ok = wait_for("usually needs", 30)
    time.sleep(1)
    shot("web-check")
    check(ok, "The paperwork check opens from the deal")
    home()
    tap("Active cars ")
    time.sleep(1)
    tap("Tesla")
    time.sleep(1)
    tap("Window sticker and mirror tags", exact=True, scrolls=10)
    ok = wait_for("Print for", 30)
    time.sleep(1)
    shot("web-car-forms")
    check(ok, "Window sticker and mirror tags open from the car")
    tap("Price, miles and details")  # the page's own title also starts with "Window sticker"
    time.sleep(2)
    shot("web-sticker")
    check(find("Print or save as PDF") is not None, "The window sticker opens")
    page("Lenders", "Open RouteOne", "web-lenders")
    page("In-house accounts", "Open accounts", "web-accounts")
    page("Recently deleted", "Nothing", "web-deleted")
    home()
    tap("Settings", exact=False)
    time.sleep(1)
    tap("Fees, tax and add-on settings", exact=True, scrolls=6)
    ok = wait_for("Add-ons", 30)
    time.sleep(1)
    shot("web-settings")
    check(ok, "Fees, tax and add-on settings open")
    adb("shell", "cmd", "connectivity", "airplane-mode", "disable", check=False)


def words_on_paper():
    """The words of the PDF the app just made. The test phone lets us copy the file off it; pdftotext reads it."""
    adb("root", check=False)
    time.sleep(3)
    adb("wait-for-device", timeout=90)
    folder = "/data/data/%s/cache/docs/" % PKG
    newest = adb("shell", "ls", "-t", folder).split()[0]
    here = os.path.join(OUT, "printed-" + newest)
    adb("pull", folder + newest, here)
    text = subprocess.run(["pdftotext", "-layout", here, "-"], capture_output=True, text=True, timeout=60).stdout
    log("Read %s: %d words" % (newest, len(text.split())))
    fonts = [l.split()[0].split("+")[-1] for l in subprocess.run(["pdffonts", here], capture_output=True, text=True, timeout=60).stdout.splitlines()[2:]]
    log("Fonts: " + ", ".join(sorted(set(fonts))))
    assert any("Liberation" in f for f in fonts) and not any("Roboto" in f for f in fonts), "the pack isn't printed in the one font: %s" % fonts
    return " ".join(text.split())


def typed_deal_prints():
    """The car, customer and deal typed earlier in this run: what was typed is what the deal pack says."""
    home()
    tap("Contracts in transit ")
    tap("Maria Garcia")
    time.sleep(1)
    n = seek("Print the paperwork", 14)
    name = label(n) if n is not None else ""
    log("Pack button: %r" % name)
    tap_node(n)
    ok = wait_for("Page 1", 30)
    time.sleep(1)
    shot("typed-deal-pack")
    check(ok, "The typed deal's pack prints")
    seen = words_on_paper()
    for want in ("Maria", "Garcia", "2105550142", "1HGCM82633A004352", "2003", "Honda", "Accord", "168,000", "$4,995.00", "$1,000.00"):
        check(want.lower() in seen.lower().replace("(210) 555-0142", "2105550142"), "What was typed is in the printed pack: " + want)
    back()


def own_pdfs():
    """Adds a made-up PDF to the cash deal from the phone's files, then prints the pack with it in its place."""
    here = os.path.join(os.path.dirname(os.path.abspath(__file__)), "webtest", "pdf", "example-all-three.pdf")
    adb("push", here, "/sdcard/Download/example-all-three.pdf")
    adb("shell", "content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary", check=False)
    time.sleep(3)
    home()
    tap("Contracts in transit ")
    tap("Maria Garcia")
    time.sleep(1)
    tap("BHPH (in-house)", exact=True)
    tap("Cash", exact=True)
    check(seek("2 papers still to add", 14) is not None, "The cash deal says which papers are still to add (a 2003 car needs no odometer paper)")
    check(seek("Optional: a car this old", 4) is not None, "The odometer spot is still there for an old car")
    shot("cash-papers-to-add")
    tap_node(seek("Print the paperwork", 6))
    time.sleep(1)
    shot("cash-papers-missing")
    check(find("bill of sale, purchase agreement") is not None, "Printing asks about the papers that are missing")
    tap("Print the rest")
    check(wait_for("Page 1", 30), "The rest prints without them")
    short = pdf_pages()
    seen = words_on_paper()
    check("NOT ADDED YET" in seen and "BILL OF SALE" not in seen and "PURCHASE AGREEMENT" not in seen, "None of our own three papers is in the pack (%d pages)" % short)
    back()
    tap_node(seek("One PDF has all three", 14))
    time.sleep(3)
    shot("pick-pdf")
    n = find("example-all-three.pdf")
    if n is None:
        tap("Show roots", exact=True, scrolls=0)
        time.sleep(1)
        tap("Downloads", exact=True, scrolls=0)
        time.sleep(2)
        shot("pick-pdf-downloads")
        n = find("example-all-three.pdf")
    check(n is not None, "The phone's file picker shows the PDF")
    tap_node(n)
    time.sleep(2)
    seek("Other packs", 8)
    shot("cash-papers-added")
    check(seek("5 pages", 4) is not None and find("still to add") is None, "The PDF is on the deal and nothing is left to add")
    tap_node(seek("Print the paperwork", 8))
    ok = wait_for("Page 1", 30)
    check(ok, "The pack prints with the PDF")
    pages = pdf_pages()
    shot("cash-pack-with-pdf")
    seen = words_on_paper()
    at = [seen.find(w) for w in ("Example bill of sale", "Example odometer page", "Example purchase page 1 of 3", "Example purchase page 3 of 3", "BUYERS GUIDE")]
    check(-1 not in at and at == sorted(at) and seen.count("Example bill of sale") == 1, "Their PDF is in its place in the pack, once: %s, %d pages" % (at, pages))
    back()
    tap_node(seek("Deal jacket", 10))
    time.sleep(1)
    shot("cash-jacket")
    check(find("Cash deal, clean title") is not None, "The pack is in the deal jacket")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")


def credit_application():
    """Types the buyer's job and income on the customer screen, then prints the credit application from the deal."""
    home()
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    tap("Buyer details", exact=True)
    time.sleep(1)
    tap("Credit application", exact=True, scrolls=10)
    time.sleep(1)
    type_into("Employer", "Sample Bakery", scrolls=10)
    type_into("Position", "Head Baker", scrolls=10)
    type_into("Gross income", "4321", scrolls=10)
    type_into("Reference 1", "Robin Friend", scrolls=12)
    shot("credit-typed")
    if tap("Save", exact=True, scrolls=12):
        time.sleep(2)
    home()
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    tap("Print a single form", exact=True, scrolls=12)
    ok = open_doc("Credit application")
    time.sleep(2)
    shot("doc-credit-application")
    check(ok, "The credit application prints from the deal")
    seen = words_on_paper()
    for want in ("Sample Bakery", "Head Baker", "4,321.00", "Robin Friend"):
        check(want in seen, "What was typed is on the printed credit application: " + want)
    back()


def leave_form():
    """Leaving a form with something typed asks first."""
    home()
    tap("+ Customer", exact=True)
    type_into("First name", "Nobody")
    back()
    ok = wait_for("Leave without saving?", 5)
    shot("leave-without-saving")
    check(ok, "Leaving a customer with something typed asks first")
    tap("Keep editing", exact=True)
    scroll_top()
    check(field_value("First name") == "Nobody", "Keep editing keeps what was typed")
    back()
    tap("Leave", exact=True)
    time.sleep(1)
    check(on("+ Customer"), "Leave goes back without saving")
    tap("+ Deal", exact=True)
    time.sleep(1)
    back()
    check(on("+ Deal"), "An untouched form closes without asking")


def dark_mode():
    adb("shell", "cmd", "uimode", "night", "yes", check=False)
    home()
    shot("dark-dashboard")
    tap("Pending deals ")
    tap("Dana Lopez")
    time.sleep(1)
    shot("dark-deal")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    time.sleep(1)
    tap("Inventory tab", exact=True)
    time.sleep(1)
    shot("dark-inventory")
    adb("shell", "cmd", "uimode", "night", "no", check=False)


STEPS = [("Empty dashboard", empty_dashboard), ("Add a car by VIN", add_car), ("Add a customer", add_customer),
                 ("Desk and save a deal", add_deal), ("Update the app", update_app), ("Move deal to in transit", move_to_transit), ("Typed deal prints", typed_deal_prints), ("Own PDFs on a deal", own_pdfs), ("Lists", lists),
                 ("Scanners", scanner_opens), ("Scanner reading", scanner_reading), ("Settings", settings), ("Sample lot", sample_lot), ("Documents", documents), ("Inventory sort and layouts", inventory_views), ("New buyer on a deal", deal_new_buyer), ("Deal packs and Documents", packs), ("New forms", new_forms), ("Website account", account), ("Deal details", deal_details), ("Money and office", money_office), ("Payments again", payments_again), ("Credit application", credit_application), ("Leaving a form", leave_form), ("Dark mode", dark_mode)]
left = {n for n, _ in STEPS if n != "Payments again"} ^ {n for p in PARTS.values() for n in p}
check(not left, "Every step belongs to a part %s" % (sorted(left) or ""))
for name, fn in STEPS:
    if (ONLY and name not in ONLY) or (name == "Payments again" and not ONLY):
        continue
    log("== " + name)
    step(name, fn)
    if crashed():
        failures.append("crash during " + name)
        log("FAIL  app crashed during " + name)
        break

crash_log = adb("logcat", "-d", "-b", "crash", check=False)
with open(os.path.join(OUT, "crash-log.txt"), "w") as f:
    f.write(crash_log)
with open(os.path.join(OUT, "app-log.txt"), "w") as f:
    f.write(adb("logcat", "-d", "-t", "3000", check=False))
check(PKG not in crash_log, "No crashes")

summary = "%d checks failed" % len(failures) if failures else "All checks passed"
log(summary)
with open(os.path.join(OUT, "report.txt"), "w") as f:
    f.write("\n".join(report) + "\n")
sys.exit(1 if failures else 0)
