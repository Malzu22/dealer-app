// Firebase setup. On Firebase Hosting the project settings come from /__/firebase/init.json.
// Anywhere else (GitHub Pages) they come from js/firebase-config.js. On localhost it uses the emulators.
import * as F from '../vendor/firebase.js';
import { FIREBASE_CONFIG } from './firebase-config.js';

const local = ['localhost', '127.0.0.1'].includes(location.hostname);
let config = null;
if (FIREBASE_CONFIG && FIREBASE_CONFIG.projectId) config = FIREBASE_CONFIG;
else {
  try {
    const r = await fetch('/__/firebase/init.json');
    if (r.ok) config = await r.json();
  } catch { /* not on Firebase Hosting */ }
}
if (!config && local) config = { apiKey: 'demo-key', authDomain: 'localhost', projectId: 'demo-dealer-desk' };
if (!config || !config.projectId) {
  document.body.innerHTML = `<div style="font-family:system-ui,sans-serif;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0f2238;padding:20px">
    <div style="background:#fff;border-radius:14px;padding:30px;max-width:460px"><h1 style="margin:0 0 8px">Dealer Desk</h1>
    <p style="color:#556">Almost ready. The site is online, but it isn't connected to its Firebase database yet, so nobody can sign in.</p>
    <p style="color:#556;font-size:14px">Owner: add your Firebase web settings to <code>web/js/firebase-config.js</code>.</p></div></div>`;
  throw new Error('Dealer Desk: Firebase settings missing');
}

export { config };
export const app = F.initializeApp(config);
export const auth = F.getAuth(app);
export const db = F.getFirestore(app);
export const storage = F.getStorage(app);
if (local) {
  F.connectAuthEmulator(auth, 'http://' + location.hostname + ':9099', { disableWarnings: true });
  F.connectFirestoreEmulator(db, location.hostname, 8080);
  F.connectStorageEmulator(storage, location.hostname, 9199);
}
export { F };
