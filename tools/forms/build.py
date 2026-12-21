#!/usr/bin/env python3
"""Builds the website's official forms from the PDFs in tools/forms/pdf (or the phone app's assets/forms).

Each page that prints becomes a grayscale picture in web/forms/, and web/forms/official.json says
where on the page each filled-in box goes (in points from the top left of a letter page).
Run: python3 tools/forms/build.py   (needs pypdf, Pillow and poppler's pdftoppm)
"""
import json, os, subprocess, sys, tempfile
import pypdf
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'web', 'forms')
DPI = 170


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
    out = []
    for pi, page in enumerate(reader.pages):
        for a in page.get('/Annots') or []:
            a = a.get_object()
            if a.get('/Subtype') != '/Widget':
                continue
            on = []
            ap = a.get('/AP')
            if ap and '/N' in ap and hasattr(ap['/N'], 'keys') and (a.get('/FT') or a.get('/Parent', {}).get('/FT') if False else True):
                try:
                    on = [k for k in ap['/N'].keys() if k not in ('/Off',)]
                except Exception:
                    on = []
            out.append({'page': pi, 'name': fq(a), 'rect': [float(x) for x in a['/Rect']], 'on': on})
    return out


def render(pdf, stem, pages):
    os.makedirs(OUT, exist_ok=True)
    sizes = {}
    with tempfile.TemporaryDirectory() as tmp:
        for pi in pages:
            base = os.path.join(tmp, 'p')
            subprocess.run(['pdftoppm', '-r', str(DPI), '-f', str(pi + 1), '-l', str(pi + 1), '-singlefile',
                            '-hide-annotations', '-png', pdf, base], check=True)
            im = Image.open(base + '.png').convert('L')
            if im.width > im.height:  # a landscape page prints turned onto a portrait sheet
                im = im.rotate(90, expand=True)
            name = f'{stem}-{pi + 1}.png'
            im.quantize(16).save(os.path.join(OUT, name), optimize=True)
            sizes[pi] = name
    return sizes


def main():
    cfg = json.load(open(os.path.join(HERE, 'official.json')))
    files = {}
    for key, c in cfg.items():
        if key.startswith('_'):
            continue
        files.setdefault(c['file'], set()).update(c['pages'] + c.get('pages_implied', []))
    imgs, wid, dims = {}, {}, {}
    for f, pages in files.items():
        path = os.path.join(HERE, 'pdf', f)
        if not os.path.exists(path):  # the phone app bundles some of the same PDFs
            path = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'forms', f)
        r = pypdf.PdfReader(path)
        wid[f] = widgets(r)
        dims[f] = [(float(p.mediabox.width), float(p.mediabox.height)) for p in r.pages]
        imgs[f] = render(path, os.path.splitext(f)[0], sorted(pages))
    out = {}
    for key, c in cfg.items():
        if key.startswith('_'):
            continue
        f = c['file']
        printed = set(c['pages'] + c.get('pages_implied', []))
        ws = [w for w in wid[f] if w['page'] in printed]

        def box(w):
            x0, y0, x1, y1 = w['rect']
            h = dims[f][w['page']][1]
            return [round(x0, 1), round(h - y1, 1), round(x1 - x0, 1), round(y1 - y0, 1)]

        fields, checks, missing = [], [], []
        for name, tpl in c.get('fields', {}).items():
            hits = [w for w in ws if w['name'] == name or w['name'].split('.')[-1] == name]
            if not hits:
                missing.append(name)
            for w in hits:
                fields.append({'p': w['page'], 'r': box(w), 't': tpl})
        for name, on, cond in c.get('checks', []):
            hits = [w for w in ws if (w['name'] == name or w['name'].split('.')[-1] == name) and on in w['on']]
            if not hits:
                missing.append(name + ' ' + on)
            for w in hits:
                checks.append({'p': w['page'], 'r': box(w), 'c': cond})
        if missing:
            print(key, 'missing boxes:', missing, file=sys.stderr)
        out[key] = {k: c[k] for k in ('title', 'short', 'cat', 'pages', 'pages_implied', 'needs') if k in c}
        out[key]['img'] = {str(p): 'forms/' + imgs[f][p] for p in sorted(printed)}
        out[key]['fields'] = fields
        out[key]['checks'] = checks
    with open(os.path.join(OUT, 'official.json'), 'w') as fh:
        json.dump(out, fh, separators=(',', ':'))
    print('wrote', len(out), 'forms,', sum(len(v) for v in imgs.values()), 'pages')


if __name__ == '__main__':
    main()
