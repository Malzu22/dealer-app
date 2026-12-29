#!/usr/bin/env python3
"""Builds the official forms for the website and the phone app from one list, tools/forms/official.json.

  python3 tools/forms/build.py import FILE.pdf ...   add or replace a blank form downloaded from its agency:
      saves a small copy of its printed pages in the phone app's assets/forms (the look is unchanged; the form's own
      boxes, buttons and scripts are taken out) and where each box was in tools/forms/widgets.json
  python3 tools/forms/build.py                       makes the pictures in web/forms/ and official.json for both apps

official.json for the apps says where on the page each filled-in box goes, in points from the top left of a letter page.
Needs pypdf, Pillow and poppler's pdftoppm.
"""
import json, logging, os, shutil, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor
import pypdf
from pypdf.generic import ArrayObject, DecodedStreamObject, NameObject, RectangleObject
from PIL import Image

logging.disable(logging.CRITICAL)
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'web', 'forms')
PDFS = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'forms')
WIDGETS = os.path.join(HERE, 'widgets.json')
CONFIG = os.path.join(HERE, 'official.json')
DPI, W, H = 170, 612, 792


def fq(a):
    parts, o = [], a
    while o is not None:
        t = o.get('/T')
        if t is not None:
            parts.append(str(t))
        p = o.get('/Parent')
        o = p.get_object() if p is not None else None
    return '.'.join(reversed(parts))


def widgets(reader):
    """Every box of the form: page, name, place on a letter page and, for a tick box, its on states."""
    out = []
    for pi, page in enumerate(reader.pages):
        mb = page.mediabox
        sx, sy = W / float(mb.width), H / float(mb.height)
        for a in page.get('/Annots') or []:
            a = a.get_object()
            if a.get('/Subtype') != '/Widget':
                continue
            on = []
            try:
                n = a['/AP']['/N'].get_object()
                if not hasattr(n, 'get_data'):  # a tick box has one drawing per state; a text box has just the one
                    on = [k for k in n.keys() if k != '/Off']
            except Exception:
                pass
            x0, y0, x1, y1 = [float(v) for v in a['/Rect']]
            x0, x1, y0, y1 = min(x0, x1), max(x0, x1), min(y0, y1), max(y0, y1)
            r = [(x0 - float(mb.left)) * sx, (float(mb.top) - y1) * sy, (x1 - x0) * sx, (y1 - y0) * sy]
            out.append({'p': pi, 'n': fq(a), 'r': [round(v, 1) for v in r], **({'on': on} if on else {})})
    return out


def import_pdf(path):
    name = os.path.basename(path)
    r = pypdf.PdfReader(path)
    if r.is_encrypted:
        r.decrypt('')  # opens without a password, like any reader does
    known = json.load(open(WIDGETS)) if os.path.exists(WIDGETS) else {}
    known[name] = widgets(r)
    cfg = json.load(open(CONFIG))
    squares = cfg['_squares']
    keep = sorted({p for k, c in cfg.items() if k[0] != '_' and c['file'] == name for p in c['pages'] + c.get('pages_implied', [])})
    w = pypdf.PdfWriter()
    for pi in keep or range(len(r.pages)):
        page = r.pages[pi]
        for k in ('/Annots', '/AA', '/B', '/StructParents', '/Metadata', '/PieceInfo'):
            if k in page:
                del page[NameObject(k)]
        page = w.add_page(page)
        if name in squares:  # tick boxes that only the form's own boxes drew: draw the empty squares on the page
            ox, top, fx, fy = float(page.mediabox.left), float(page.mediabox.top), float(page.mediabox.width) / W, float(page.mediabox.height) / H
            box = ' '.join('%.1f %.1f %.1f %.1f re' % (ox + (b['r'][0] + .4) * fx, top - (b['r'][1] + b['r'][3] - .4) * fy, (b['r'][2] - .8) * fx, (b['r'][3] - .8) * fy)
                           for b in known[name] if b['p'] == pi and 'on' in b)
            if box:
                ink = DecodedStreamObject()
                ink.set_data(('Q q 1 g 0 G 0.7 w ' + box + ' B Q').encode())
                keep_state = DecodedStreamObject()
                keep_state.set_data(b'q ')
                old = page.get_contents()
                old_ink = DecodedStreamObject()
                old_ink.set_data(old.get_data() + b'\n')
                page[NameObject('/Contents')] = ArrayObject([w._add_object(keep_state), w._add_object(old_ink), w._add_object(ink)])
        pw, ph = float(page.mediabox.width), float(page.mediabox.height)
        if abs(pw - W) > 1 or abs(ph - H) > 1:
            page.scale(W / pw, H / ph)
            page.mediabox = RectangleObject([0, 0, W, H])
        page.compress_content_streams()
    w.compress_identical_objects(remove_duplicates=True, remove_unreferenced=True)
    os.makedirs(PDFS, exist_ok=True)
    out = os.path.join(PDFS, name)
    w.write(out)
    json.dump(dict(sorted(known.items())), open(WIDGETS, 'w'), separators=(',', ':'), ensure_ascii=False)
    print(name, 'pages', [p + 1 for p in keep], f'{os.path.getsize(path) // 1024} KB -> {os.path.getsize(out) // 1024} KB,', len(known[name]), 'boxes')


def render(f, pages):
    """A grayscale picture of each printed page. The small copy holds only the printed pages, in order."""
    os.makedirs(OUT, exist_ok=True)
    stem, names = os.path.splitext(f)[0], {}
    with tempfile.TemporaryDirectory() as tmp:
        for i, pi in enumerate(pages):
            base = os.path.join(tmp, 'p')
            subprocess.run(['pdftoppm', '-r', str(DPI), '-f', str(i + 1), '-l', str(i + 1), '-singlefile', '-png',
                            os.path.join(PDFS, f), base], check=True, stderr=subprocess.DEVNULL)
            im = Image.open(base + '.png').convert('L')
            names[pi] = f'{stem}-{pi + 1}.png'
            im.quantize(16).save(os.path.join(OUT, names[pi]), optimize=True)
    return names


def above_line(pic, r):
    """The box, moved up when the form's own line would run through what is written in it."""
    l, t, w, h = r
    S, px = DPI / 72, pic.load()
    base = t + h - (0.8 if h < 14 else min(4, h * 0.14)) - 1.6  # where the letters stand, as forms.js and OfficialForms.java put them
    xs = range(int((l + 3) * S), int((l + min(w, 60) - 3) * S), 2)
    if len(xs) < 4:
        return r
    inked = lambda y: sum(px[x, y] < 150 for x in xs) > 0.8 * len(xs)
    for y in range(min(pic.height, int((base + 2.6) * S)) - 1, int((base - 6) * S), -1):
        if inked(y):
            while inked(y - 1):
                y -= 1
            up = base + 2.4 - y / S
            if any(inked(int((base - up - 7.6) * S) + i) for i in range(5)):
                up -= 0.9  # lines this close leave room for the letters and no more
            return [l, round(t - up, 1), w, h] if up > 0 else r
    return r


def main():
    cfg = {k: c for k, c in json.load(open(CONFIG)).items() if not k.startswith('_')}
    known = json.load(open(WIDGETS))
    files = {}
    for c in cfg.values():
        files.setdefault(c['file'], set()).update(c['pages'] + c.get('pages_implied', []))
    files = {f: sorted(p) for f, p in files.items()}
    with ThreadPoolExecutor(os.cpu_count() or 2) as pool:
        imgs = dict(zip(files, pool.map(lambda f: render(f, files[f]), files)))
    pics = {n: Image.open(os.path.join(OUT, n)).convert('L') for m in imgs.values() for n in m.values()}
    for old in set(os.listdir(OUT)) - {n for m in imgs.values() for n in m.values()} - {'official.json', 'agreement.json'}:
        if old.endswith('.png'):
            os.remove(os.path.join(OUT, old))
    out, bad = {}, 0
    for key, c in cfg.items():
        f = c['file']
        printed = set(c['pages'] + c.get('pages_implied', []))
        ws = [w for w in known[f] if w['p'] in printed]
        named = lambda n: [w for w in ws if w['n'] == n] or [w for w in ws if w['n'].split('.')[-1] == n]
        fields, checks, missing = [], [], []
        for name, tpl in c.get('fields', {}).items():
            hits = named(name)
            if not hits:
                missing.append(name)
            for w in hits:
                fields.append({'p': w['p'], 'r': above_line(pics[imgs[f][w['p']]], w['r']), 't': tpl, **({'c': c['comb'][name]} if name in c.get('comb', {}) else {})})
        for name, on, cond in c.get('checks', []):
            hits = [w for w in named(name) if on in w.get('on', [])]
            if not hits:
                missing.append(name + ' ' + on)
            for w in hits:
                checks.append({'p': w['p'], 'r': w['r'], 'c': cond})
        # Forms that come with no boxes of their own have them listed in the config.
        fields += [{'p': p, 'r': above_line(pics[imgs[f][p]], r), 't': t} for p, r, t in c.get('boxes', [])]
        checks += [{'p': p, 'r': r, 'c': cond} for p, r, cond in c.get('marks', [])]
        # Small print added only to a sale's own copy, where the form's rules allow it, and the room that leaves for a detail beside it.
        for f2 in fields:
            if f2['t'] in c.get('narrow', {}):
                f2['ws'] = c['narrow'][f2['t']]
        if missing:
            bad += 1
            print(key, 'missing boxes:', missing, file=sys.stderr)
        out[key] = {k: c[k] for k in ('title', 'short', 'cat', 'src', 'pages', 'pages_implied', 'needs', 'report') if k in c}
        if 'sale_notes' in c:
            out[key]['notes'] = [{'p': p, 'x': x, 'y': y, 's': size, 't': t} for p, x, y, size, t in c['sale_notes']]
        out[key].update(pdf=f, sheet={str(p): i for i, p in enumerate(files[f])}, img={str(p): 'forms/' + imgs[f][p] for p in sorted(printed)}, fields=fields, checks=checks)
    text = json.dumps(out, separators=(',', ':'), ensure_ascii=False)
    for d in (OUT, PDFS):
        with open(os.path.join(d, 'official.json'), 'w', encoding='utf-8') as fh:
            fh.write(text)
        shutil.copy(os.path.join(HERE, 'agreement.json'), d)  # the words of the purchase agreement, for the website and the app
    print('wrote', len(out), 'forms,', sum(len(v) for v in imgs.values()), 'pages')
    return bad


if __name__ == '__main__':
    if sys.argv[1:2] == ['import']:
        for p in sys.argv[2:]:
            import_pdf(p)
    else:
        sys.exit(1 if main() else 0)
