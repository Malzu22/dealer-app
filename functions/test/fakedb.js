// Small in-memory stand-in for the Firestore Admin SDK, enough for the connector tests.
let n = 0;
export function fakeDb() {
  const store = new Map(); // path -> data
  const snap = (path, data) => ({ id: path.split('/').pop(), exists: data !== undefined, data: () => data && structuredClone(data), ref: docRef(path) });
  function docRef(path) {
    return {
      id: path.split('/').pop(), path,
      get: async () => snap(path, store.get(path)),
      set: async (d, o) => store.set(path, o?.merge ? { ...(store.get(path) || {}), ...d } : { ...d }),
      update: async d => { if (!store.has(path)) throw new Error('not found'); store.set(path, { ...store.get(path), ...d }); },
      delete: async () => store.delete(path),
      collection: c => colRef(path + '/' + c),
    };
  }
  function colRef(path, filters = [], order = null, lim = null) {
    const q = {
      doc: id => docRef(path + '/' + (id ?? 'auto' + (++n))),
      add: async d => { const r = docRef(path + '/auto' + (++n)); await r.set(d); return r; },
      where: (f, op, v) => colRef(path, [...filters, [f, op, v]], order, lim),
      orderBy: (f, dir = 'asc') => colRef(path, filters, [f, dir], lim),
      limit: k => colRef(path, filters, order, k),
      get: async () => {
        const depth = path.split('/').length + 1;
        let docs = [...store.entries()].filter(([p]) => p.startsWith(path + '/') && p.split('/').length === depth)
          .filter(([, d]) => filters.every(([f, op, v]) => op === '==' ? d[f] === v : true));
        if (order) docs.sort((a, b) => (a[1][order[0]] > b[1][order[0]] ? 1 : -1) * (order[1] === 'desc' ? -1 : 1));
        if (lim) docs = docs.slice(0, lim);
        return { docs: docs.map(([p, d]) => snap(p, d)), size: docs.length };
      },
    };
    return q;
  }
  return { doc: docRef, collection: colRef, _store: store };
}
