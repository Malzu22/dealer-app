// Bundles the parts of the Firebase web SDK Dealer Desk uses: `cd tools/vendor && npm i && npm run build`.
export { initializeApp } from 'firebase/app';
export { getAuth, onAuthStateChanged, signInWithPopup, GoogleAuthProvider, signInWithEmailAndPassword,
  createUserWithEmailAndPassword, sendPasswordResetEmail, sendEmailVerification, signOut, connectAuthEmulator, updateProfile,
  EmailAuthProvider, linkWithCredential, updatePassword, reauthenticateWithPopup, reauthenticateWithCredential } from 'firebase/auth';
export { getFirestore, initializeFirestore, persistentLocalCache, persistentMultipleTabManager, terminate,
  clearIndexedDbPersistence, waitForPendingWrites, connectFirestoreEmulator, collection, collectionGroup, doc, getDoc, getDocs, setDoc, addDoc,
  updateDoc, deleteDoc, onSnapshot, query, where, orderBy, limit, writeBatch, serverTimestamp } from 'firebase/firestore';
export { getStorage, connectStorageEmulator, ref as storageRef, uploadBytes, getDownloadURL, deleteObject } from 'firebase/storage';
