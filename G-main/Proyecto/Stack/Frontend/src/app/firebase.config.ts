// Configuración de Firebase para RedNorte
import { initializeApp, getApps, getApp } from 'firebase/app';
import { getAuth } from 'firebase/auth';

export const firebaseConfig = {
  apiKey: "AIzaSyCQhSfr3Yjhe6xDfx9sgrssq5IuvE-jwYo",
  authDomain: "rednorte-c4b1e.firebaseapp.com",
  databaseURL: "https://rednorte-c4b1e-default-rtdb.firebaseio.com",
  projectId: "rednorte-c4b1e",
  storageBucket: "rednorte-c4b1e.firebasestorage.app",
  messagingSenderId: "517296727801",
  appId: "1:517296727801:web:dbc46bf916e72d33d06428",
  measurementId: "G-4NPCLX41FL"
};

// Inicializar Firebase App Principal (si no existe ya)
export const app = getApps().length > 0 ? getApp() : initializeApp(firebaseConfig);

// Exportar la instancia de Auth para usar en el Login de la app
export const auth = getAuth(app);
