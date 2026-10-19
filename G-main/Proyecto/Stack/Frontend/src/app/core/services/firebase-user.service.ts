import { Injectable } from '@angular/core';
import { initializeApp, deleteApp } from 'firebase/app';
import { getAuth, createUserWithEmailAndPassword, inMemoryPersistence, setPersistence } from 'firebase/auth';
import { firebaseConfig } from '../../firebase.config';

@Injectable({
  providedIn: 'root'
})
export class FirebaseUserService {
  /**
   * Crea un nuevo usuario en Firebase Authentication en la nube de forma aislada
   * sin interferir con la sesión activa del Administrador o Personal de Admisión.
   */
  async crearUsuarioFirebase(email: string, password: string): Promise<{ uid: string; creado: boolean }> {
    const emailLimpio = email ? email.trim().toLowerCase() : '';
    const passLimpia = password ? password.trim() : '';

    if (!emailLimpio) {
      throw new Error('Debe proporcionar un correo electrónico válido');
    }
    if (!passLimpia || passLimpia.length < 6) {
      throw new Error('La contraseña debe tener al menos 6 caracteres');
    }

    // Instancia única y efímera de Firebase para aprovisionar
    const tempAppName = `UserProvisioning-${Date.now()}-${Math.random().toString(36).substring(2, 7)}`;
    const tempApp = initializeApp(firebaseConfig, tempAppName);
    const tempAuth = getAuth(tempApp);

    try {
      await setPersistence(tempAuth, inMemoryPersistence);
      const credencial = await createUserWithEmailAndPassword(tempAuth, emailLimpio, passLimpia);
      const uid = credencial.user.uid;

      console.log('✅ Usuario registrado exitosamente en Firebase Auth:', emailLimpio, 'UID:', uid);
      return { uid, creado: true };
    } catch (error: any) {
      if (error.code === 'auth/email-already-in-use') {
        console.warn('ℹ️ El correo ya está registrado en Firebase Auth:', emailLimpio);
        return { uid: 'EXISTING_FIREBASE_USER', creado: false };
      }

      console.error('❌ Error al crear usuario en Firebase Auth:', error);
      let mensajeAmigable = 'Error al registrar credenciales en Firebase Authentication';

      switch (error.code) {
        case 'auth/weak-password':
          mensajeAmigable = 'La contraseña debe tener al menos 6 caracteres';
          break;
        case 'auth/invalid-email':
          mensajeAmigable = 'El formato del correo electrónico no es válido';
          break;
        case 'auth/operation-not-allowed':
          mensajeAmigable = 'El proveedor de Correo/Contraseña no está habilitado en Firebase Console';
          break;
        default:
          if (error.message) {
            mensajeAmigable = error.message;
          }
      }

      throw new Error(mensajeAmigable);
    } finally {
      // Destruir la app temporal para liberar recursos y no dejar rastro en memoria
      try {
        await deleteApp(tempApp);
      } catch (delErr) {
        // Ignorar
      }
    }
  }
}
