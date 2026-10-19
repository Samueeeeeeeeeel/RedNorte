import { Injectable, NgZone } from '@angular/core';
import { Subject } from 'rxjs';
import { getDatabase, ref, onValue } from 'firebase/database';
import { app } from '../../firebase.config';

@Injectable({
  providedIn: 'root'
})
export class RealtimeSyncService {
  private triageUpdates = new Subject<void>();

  // Observable para que los componentes se suscriban
  public triageUpdates$ = this.triageUpdates.asObservable();

  constructor(private ngZone: NgZone) {
    this.iniciarEscuchaTriage();
  }

  private iniciarEscuchaTriage() {
    try {
      const db = getDatabase(app);
      const triageRef = ref(db, 'notificaciones/triage');

      // onValue mantiene un canal WebSocket activo y persistente con Firebase
      onValue(triageRef, (snapshot) => {
        const data = snapshot.val();
        if (data && data.lastUpdate) {
          console.log('⚡ Firebase RTDB: Señal en tiempo real recibida vía WebSocket, actualizando tablero...');
          this.ngZone.run(() => {
            this.triageUpdates.next();
          });
        }
      }, (error: any) => {
        console.warn('⚠️ Firebase RTDB: Permiso denegado o error de reglas de seguridad en Firebase Console:', error?.message);
      });
    } catch (err) {
      console.error('Error al inicializar listener RTDB:', err);
    }
  }
}
