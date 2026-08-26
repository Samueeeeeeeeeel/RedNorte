import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { Dashboard } from './dashboard';
import { PacienteService } from '../core/services/paciente.service';
import { TriageService } from '../core/services/triage.service';

describe('Dashboard', () => {
  let component: Dashboard;
  let fixture: ComponentFixture<Dashboard>;

  beforeEach(async () => {
    const pacienteServiceMock = {
      listarPacientes: () => of([]),
      actualizarDatosClinicos: () => of({}),
      activarPaciente: () => of({}),
      desactivarPaciente: () => of({}),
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

    await TestBed.configureTestingModule({
      imports: [Dashboard],
      providers: [
        provideHttpClient(),
        provideRouter([]),
        { provide: PacienteService, useValue: pacienteServiceMock },
        { provide: TriageService, useValue: triageServiceMock }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(Dashboard);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
