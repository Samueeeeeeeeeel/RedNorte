export const environment = {
  production: false,
  // En producción, usamos ruta relativa '/api' para que Firebase Hosting
  // haga proxy a Cloud Run (mismo origen = sin CORS).
  // En desarrollo local, apuntamos directo al backend local.
  apiUrl: (typeof window !== 'undefined' && (window.location.hostname === 'localhost' || window.location.hostname === '127.0.0.1'))
    ? 'http://localhost:8080/api'
    : '/api',
  firebase: {
    apiKey: "AIzaSyCQhSfr3Yjhe6xDfx9sgrssq5IuvE-jwYo",
    authDomain: "rednorte-c4b1e.firebaseapp.com",
    projectId: "rednorte-c4b1e",
    storageBucket: "rednorte-c4b1e.firebasestorage.app",
    messagingSenderId: "517296727801",
    appId: "1:517296727801:web:dbc46bf916e72d33d06428",
    measurementId: "G-4NPCLX41FL"
  }
};
