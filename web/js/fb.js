// Firebase setup. On Firebase Hosting the project settings come from /__/firebase/init.json,
// so nothing has to be pasted in. On localhost it talks to the Firebase emulators.
import * as F from '../vendor/firebase.js';

const local = ['localhost', '127.0.0.1'].includes(location.hostname);
let config;
try {
  config = await (await fetch('/__/firebase/init.json')).json();
} catch {
  config = { apiKey: 'demo-key', authDomain: 'localhost', projectId: 'demo-dealer-desk' };
}
if (local && !config.projectId) config.projectId = 'demo-dealer-desk';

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
