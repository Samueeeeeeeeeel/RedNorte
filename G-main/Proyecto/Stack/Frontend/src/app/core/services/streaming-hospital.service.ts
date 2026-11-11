import { Injectable, NgZone } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { BehaviorSubject, Observable, Subject } from 'rxjs';
import { environment } from '../../../environments/environment';

@Injectable({
  providedIn: 'root'
})
export class StreamingHospitalService {
  private ws: WebSocket | null = null;
  private reconnectTimer: any = null;
  private heartbeatTimer: any = null;

  public readonly conexionActiva$ = new BehaviorSubject<boolean>(false);
  public readonly alertasPanicoLab$ = new Subject<any>();
  public readonly resultadosLab$ = new Subject<any>();
  public readonly triageActualizaciones$ = new Subject<any>();
  public readonly metricasSaturacion$ = new BehaviorSubject<any | null>(null);

  constructor(
    private http: HttpClient,
    private ngZone: NgZone
  ) {
    this.conectarWebSocketStomp();
  }

  private getHeaders(): HttpHeaders {
    const token = typeof localStorage !== 'undefined' ? localStorage.getItem('token_clinica') : null;
    return new HttpHeaders({
      'Content-Type': 'application/json',
      ...(token ? { 'Authorization': `Bearer ${token}` } : {})
    });
  }

  private resolverUrlWebSocket(): string {
    if (typeof window === 'undefined') {
      return 'ws://localhost:8080/api/ws-rednorte';
    }
    if (environment.apiUrl.startsWith('http://') || environment.apiUrl.startsWith('https://')) {
      return environment.apiUrl.replace(/^http/, 'ws') + '/ws-rednorte';
    }
    const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    return `${proto}//${window.location.host}/api/ws-rednorte`;
  }

  public conectarWebSocketStomp(): void {
    if (typeof window === 'undefined') return;
    if (this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) {
      return;
    }

    const wsUrl = this.resolverUrlWebSocket();
    try {
      this.ws = new WebSocket(wsUrl);

      this.ws.onopen = () => {
        // Handshake STOMP 1.2
        const connectFrame = 'CONNECT\naccept-version:1.1,1.2\nheart-beat:10000,10000\n\n\u0000';
        this.ws?.send(connectFrame);
      };

      this.ws.onmessage = (event: MessageEvent) => {
        const raw = typeof event.data === 'string' ? event.data : '';
        if (!raw || raw === '\n' || raw === '\r\n') {
          return; // Heartbeat frame
        }

        const frames = raw.split('\u0000').filter(f => f.trim().length > 0);
        for (const frame of frames) {
          this.procesarFrameStomp(frame.trimStart());
        }
      };

      this.ws.onclose = () => {
        this.ngZone.run(() => this.conexionActiva$.next(false));
        this.limpiarHeartbeat();
        this.programarReconexion();
      };

      this.ws.onerror = () => {
        this.ngZone.run(() => this.conexionActiva$.next(false));
      };
    } catch {
      this.programarReconexion();
    }
  }

  private procesarFrameStomp(frame: string): void {
    if (frame.startsWith('CONNECTED')) {
      this.ngZone.run(() => this.conexionActiva$.next(true));
      this.suscribirCanalesStomp();
      this.iniciarHeartbeat();
      return;
    }

    if (frame.startsWith('MESSAGE')) {
      const separatorIdx = frame.indexOf('\n\n');
      if (separatorIdx === -1) return;

      const headerBlock = frame.substring(0, separatorIdx);
      const bodyStr = frame.substring(separatorIdx + 2).replace(/\u0000/g, '').trim();

      let destination = '';
      for (const line of headerBlock.split('\n')) {
        if (line.toLowerCase().startsWith('destination:')) {
          destination = line.substring('destination:'.length).trim();
          break;
        }
      }

      if (!bodyStr) return;

      try {
        const payload = JSON.parse(bodyStr);
        this.ngZone.run(() => {
          if (destination === '/topic/alertas-laboratorio') {
            this.alertasPanicoLab$.next(payload);
          } else if (destination === '/topic/resultados-laboratorio') {
            this.resultadosLab$.next(payload);
          } else if (destination === '/topic/triage-actualizaciones') {
            this.triageActualizaciones$.next(payload);
          } else if (destination === '/topic/metricas-urgencia') {
            this.metricasSaturacion$.next(payload);
          }
        });
      } catch (e) {
        console.warn('Error parseando mensaje STOMP:', e);
      }
    }
  }

  private suscribirCanalesStomp(): void {
    if (!this.ws || this.ws.readyState !== WebSocket.OPEN) return;

    const canales = [
      { id: 'sub-alertas-lab', dest: '/topic/alertas-laboratorio' },
      { id: 'sub-resultados-lab', dest: '/topic/resultados-laboratorio' },
      { id: 'sub-triage-upd', dest: '/topic/triage-actualizaciones' },
      { id: 'sub-metricas-urg', dest: '/topic/metricas-urgencia' }
    ];

    for (const c of canales) {
      const subFrame = `SUBSCRIBE\nid:${c.id}\ndestination:${c.dest}\n\n\u0000`;
      this.ws.send(subFrame);
    }
  }

  private iniciarHeartbeat(): void {
    this.limpiarHeartbeat();
    this.heartbeatTimer = setInterval(() => {
      if (this.ws && this.ws.readyState === WebSocket.OPEN) {
        this.ws.send('\n');
      }
    }, 10000);
  }

  private limpiarHeartbeat(): void {
    if (this.heartbeatTimer) {
      clearInterval(this.heartbeatTimer);
      this.heartbeatTimer = null;
    }
  }

  private programarReconexion(): void {
    if (this.reconnectTimer) return;
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.conectarWebSocketStomp();
    }, 3000);
  }

  // ── Endpoints HTTP Propuesta 4 (Laboratorio LIS & Valores de Pánico) ──────
  emitirResultadoLaboratorio(payload: any): Observable<any> {
    return this.http.post(`${environment.apiUrl}/laboratorio/emitir-resultado`, payload, {
      headers: this.getHeaders()
    });
  }

  obtenerCatalogoExamenes(): Observable<any[]> {
    return this.http.get<any[]>(`${environment.apiUrl}/laboratorio/catalogo-examenes`, {
      headers: this.getHeaders()
    });
  }

  obtenerHistorialStream(): Observable<any> {
    return this.http.get<any>(`${environment.apiUrl}/laboratorio/historial`, {
      headers: this.getHeaders()
    });
  }

  ejecutarReplayOffsetCero(): Observable<any> {
    return this.http.post<any>(`${environment.apiUrl}/laboratorio/replay`, {}, {
      headers: this.getHeaders()
    });
  }

  // ── Endpoints HTTP Propuesta 3 (Dashboard Operativo de Saturación) ────────
  obtenerSnapshotSaturacion(): Observable<any> {
    return this.http.get<any>(`${environment.apiUrl}/streaming/saturacion/snapshot`, {
      headers: this.getHeaders()
    });
  }

  simularEventoSaturacion(modo: 'ARRIBO_URGENCIA' | 'OLA_SATURACION' | 'LIBERAR_CAMAS'): Observable<any> {
    return this.http.post<any>(`${environment.apiUrl}/streaming/saturacion/simular-evento`, { modo }, {
      headers: this.getHeaders()
    });
  }

  liberarBoxEspecifico(box: any): Observable<any> {
    return this.http.post<any>(`${environment.apiUrl}/streaming/saturacion/simular-evento`, {
      modo: 'LIBERAR_BOX',
      boxId: box?.boxId,
      rutPaciente: box?.rutPaciente,
      nombrePaciente: box?.nombrePaciente
    }, {
      headers: this.getHeaders()
    });
  }

  gestionarBoxTriageEnfermeria(
    accion: 'INICIAR_EVALUACION' | 'CANCELAR_EVALUACION',
    rutPaciente: string,
    nombrePaciente: string,
    profesional: string
  ): Observable<any> {
    return this.http.post<any>(`${environment.apiUrl}/streaming/saturacion/triage-enfermeria`, {
      accion,
      rutPaciente,
      nombrePaciente,
      profesional
    }, {
      headers: this.getHeaders()
    });
  }

  adscribirMedicoABox(
    boxId: string,
    nombreMedico: string,
    rutMedico: string = '',
    especialidad: string = 'Medicina General',
    accion: 'ASIGNAR' | 'LIBERAR' = 'ASIGNAR'
  ): Observable<any> {
    return this.http.post<any>(`${environment.apiUrl}/streaming/saturacion/medico-box`, {
      boxId,
      nombreMedico,
      rutMedico,
      especialidad,
      accion
    }, {
      headers: this.getHeaders()
    });
  }

  obtenerMedicosEnTurno(): Observable<any> {
    return this.http.get<any>(`${environment.apiUrl}/streaming/saturacion/medicos-turnos`, {
      headers: this.getHeaders()
    });
  }
}

