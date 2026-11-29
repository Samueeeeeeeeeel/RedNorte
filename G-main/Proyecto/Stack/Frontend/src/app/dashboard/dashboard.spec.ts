import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { BehaviorSubject, of, Subject } from 'rxjs';

import { Dashboard } from './dashboard';
import { PacienteService } from '../core/services/paciente.service';
import { TriageService } from '../core/services/triage.service';
import { StreamingHospitalService } from '../core/services/streaming-hospital.service';
import { RealtimeSyncService } from '../core/services/realtime-sync.service';
import { FirebaseUserService } from '../core/services/firebase-user.service';

describe('Dashboard', () => {
  let component: Dashboard;
  let fixture: ComponentFixture<Dashboard>;

  beforeEach(async () => {
    localStorage.clear();

    const pacienteServiceMock = {
      listarPacientes: () => of([]),
      obtenerMedicos: () => of([]),
      listarUsuariosAdmin: () => of([]),
      actualizarDatosClinicos: () => of({}),
      activarPaciente: () => of({}),
      desactivarPaciente: () => of({}),
      activarUsuarioAdmin: () => of({}),
      desactivarUsuarioAdmin: () => of({}),
      registrarPaciente: () => of({}),
      registrarPersonalAdmin: () => of({}),
      cambiarPassword: () => of({})
    };

    const triageServiceMock = {
      obtenerActivos: () => of([]),
      obtenerReportes: () => of({
        totalEnEspera: 0,
        totalEnAtencion: 0,
        totalAtendidos: 0,
        tiempoPromedioEsperaMinutos: 0,
        distribucionPorUrgencia: {},
        distribucionPorPrevision: {}
      }),
      obtenerTodos: () => of([]),
      ingresarTriage: () => of({}),
      iniciarAtencion: () => of({}),
      darAlta: () => of({})
    };

    const streamingServiceMock = {
      conexionActiva$: new BehaviorSubject<boolean>(false),
      alertasPanicoLab$: new Subject<any>(),
      resultadosLab$: new Subject<any>(),
      triageActualizaciones$: new Subject<any>(),
      metricasSaturacion$: new BehaviorSubject<any | null>(null),
      obtenerSnapshotSaturacion: () => of(null),
      adscribirMedicoABox: () => of({})
    };

    const realtimeSyncMock = {
      triageUpdates$: new Subject<void>().asObservable()
    };

    const firebaseUserMock = {
      sincronizarUsuario: () => Promise.resolve()
    };

    await TestBed.configureTestingModule({
      imports: [Dashboard],
      providers: [
        provideHttpClient(),
        provideRouter([]),
        { provide: PacienteService, useValue: pacienteServiceMock },
        { provide: TriageService, useValue: triageServiceMock },
        { provide: StreamingHospitalService, useValue: streamingServiceMock },
        { provide: RealtimeSyncService, useValue: realtimeSyncMock },
        { provide: FirebaseUserService, useValue: firebaseUserMock }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(Dashboard);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create properly without opening live WebSockets', () => {
    expect(component).toBeTruthy();
  });

  it('should force Paciente view when user only holds ROLE_PACIENTE (MC-03 regression)', () => {
    localStorage.setItem('user_roles', JSON.stringify(['ROLE_PACIENTE']));
    localStorage.setItem('portalSeleccionado', 'Médico');
    const fx = TestBed.createComponent(Dashboard);
    fx.detectChanges();
    expect(fx.componentInstance.rolActual).toBe('Paciente');
    expect(fx.componentInstance.vistaActual).toBe('paciente');
  });
});
