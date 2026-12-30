// Wide tables on a phone: each line becomes a small card with its own labels, so nothing hides off the right edge.
// The look is in app.css, under "Phones". This only copies each column's heading onto its cells.
export function label(root = document) {
  root.querySelectorAll('.tw > table:not([data-lab])').forEach(t => {
    const heads = [...t.querySelectorAll('thead th')].map(h => [...h.childNodes].map(n => n.textContent.trim()).filter(Boolean).join(' '));
    if (!heads.length) return;
    t.dataset.lab = '1';
    t.querySelectorAll('tbody tr').forEach(r => [...r.children].forEach((c, i) => {
      if (heads[i]) c.dataset.l = heads[i];
      if (!c.textContent.trim() && !c.querySelector('input,select,img')) c.classList.add('nil');
    }));
  });
}
export const isNarrow = () => (globalThis.innerWidth || 1000) <= 640;
label();
new MutationObserver(() => label()).observe(document.body, { childList: true, subtree: true });
