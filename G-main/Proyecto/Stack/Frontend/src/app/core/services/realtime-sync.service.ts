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
    const db = getDatabase(app);
    const triageRef = ref(db, 'notificaciones/triage');

    // onValue se ejecuta cada vez que hay un cambio en el nodo
    onValue(triageRef, (snapshot) => {
      const data = snapshot.val();
      if (data && data.lastUpdate) {
        console.log('Firebase RTDB: Actualización detectada, recargando Triage...');
        this.ngZone.run(() => {
          this.triageUpdates.next();
        });
      }
    });
  }
}
