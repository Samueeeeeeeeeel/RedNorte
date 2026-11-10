import { Component, Input, Output, EventEmitter, OnInit, OnDestroy, OnChanges, SimpleChanges, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { StreamingHospitalService } from '../../../core/services/streaming-hospital.service';

@Component({
  selector: 'app-laboratorio-emisor',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './laboratorio-emisor.component.html',
  styleUrl: './laboratorio-emisor.component.scss'
})
export class LaboratorioEmisorComponent implements OnInit, OnChanges, OnDestroy {
  @Input() pacientes: any[] = [];
  @Input() listaTriage: any[] = [];
  @Input() nombreUsuario: string = 'TM. Claudia Morales Valenzuela';
  @Output() onResultadoEmitido = new EventEmitter<any>();

  catalogoExamenes: any[] = [
    {
      codigoExamen: 'LAB-TROP-I',
      nombreExamen: 'Troponina I Ultrasensible',
      unidadMedida: 'ng/mL',
      rangoNormal: '< 0.04 ng/mL',
      umbralCritico: 0.40,
      presetNormal: 0.02,
      presetPanico: 1.45,
      diagnosticoCritico: 'Síndrome Coronario Agudo (Infarto Miocárdico)'
    },
    {
      codigoExamen: 'LAB-LACT',
      nombreExamen: 'Lactato Arterial en Sangre',
      unidadMedida: 'mmol/L',
      rangoNormal: '0.5 - 2.0 mmol/L',
      umbralCritico: 4.0,
      presetNormal: 1.2,
      presetPanico: 5.8,
      diagnosticoCritico: 'Sepsis Grave / Shock Séptico'
    },
    {
      codigoExamen: 'LAB-POT-K',
      nombreExamen: 'Potasio Plasmático (Kalemia)',
      unidadMedida: 'mEq/L',
      rangoNormal: '3.5 - 5.0 mEq/L',
      umbralCritico: 6.5,
      presetNormal: 4.2,
      presetPanico: 7.1,
      diagnosticoCritico: 'Riesgo Inminente de Paro Cardiorrespiratorio'
    },
    {
      codigoExamen: 'LAB-HGB',
      nombreExamen: 'Hemoglobina Sérica',
      unidadMedida: 'g/dL',
      rangoNormal: '12.0 - 16.0 g/dL',
      umbralCritico: 7.0,
      presetNormal: 13.8,
      presetPanico: 5.4,
      diagnosticoCritico: 'Anemia Severa / Hemorragia Interna Activa'
    },
    {
      codigoExamen: 'LAB-GLIC',
      nombreExamen: 'Glicemia Venosa de Urgencia',
      unidadMedida: 'mg/dL',
      rangoNormal: '70 - 110 mg/dL',
      umbralCritico: 450.0,
      presetNormal: 94.0,
      presetPanico: 520.0,
      diagnosticoCritico: 'Cetoacidosis Diabética / Coma Hiperosmolar'
    }
  ];

  pacienteSeleccionadoKey: string = '';
  examenSeleccionadoCodigo: string = 'LAB-TROP-I';
  valorMedido: number = 1.45;
  esModoPanico: boolean = true;
  transmitiendo: boolean = false;
  wsConectado: boolean = false;

  ultimoResultadoTransmitido: any = null;
  historialResultados: any[] = [];
  historialEscalamientos: any[] = [];

  // Estado de Replay (OffsetSpecification.first())
  ejecutandoReplay: boolean = false;
  datosReplay: any = null;

  private subs: Subscription[] = [];

  constructor(
    private streamingService: StreamingHospitalService,
    private cdr: ChangeDetectorRef
  ) {}

  ngOnInit(): void {
    this.subs.push(
      this.streamingService.conexionActiva$.subscribe(activo => {
        this.wsConectado = activo;
        this.cdr.detectChanges();
      }),
      this.streamingService.resultadosLab$.subscribe(res => {
        if (res && !this.historialResultados.some(r => r.eventId === res.eventId)) {
          this.historialResultados.unshift(res);
          this.cdr.detectChanges();
        }
      }),
      this.streamingService.alertasPanicoLab$.subscribe(alerta => {
        if (alerta?.escalamiento) {
          this.historialEscalamientos.unshift(alerta.escalamiento);
          this.cdr.detectChanges();
        }
      }),
      this.streamingService.triageActualizaciones$.subscribe(() => {
        // Cuando la enfermera envía una nueva evaluación con orden de laboratorio o cambia el triage, recargar lista
        this.onResultadoEmitido.emit({ recargar: true });
      })
    );

    this.streamingService.obtenerCatalogoExamenes().subscribe({
      next: (cat) => {
        if (cat && cat.length > 0) {
          this.catalogoExamenes = cat;
          this.cdr.detectChanges();
        }
      },
      error: () => {}
    });

    this.cargarHistorialStream();
    this.autoseleccionarPacienteInicial();
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['listaTriage']) {
      this.autoseleccionarPacienteInicial();
    }
  }

  ngOnDestroy(): void {
    this.subs.forEach(s => s.unsubscribe());
  }

  get examenActual(): any {
    return this.catalogoExamenes.find(e => e.codigoExamen === this.examenSeleccionadoCodigo) || this.catalogoExamenes[0];
  }

  /**
   * Solo muestra pacientes que ya fueron evaluados por la Enfermera (EN_EVALUACION / EN_ATENCION)
   * y que tienen una orden de muestra de laboratorio activa ([ORDEN_LAB:...]) emitida en la evaluación.
   */
  get candidatosSalaEspera(): any[] {
    if (!this.listaTriage || this.listaTriage.length === 0) {
      return [];
    }
    return this.listaTriage
      .filter(t => {
        const estadoValido = t.estado === 'EN_EVALUACION' || t.estado === 'EN_ATENCION';
        const obs = t.observaciones || '';
        const tieneOrdenActiva = obs.includes('[ORDEN_LAB:');
        return estadoValido && tieneOrdenActiva;
      })
      .map(t => {
        const obs = t.observaciones || '';
        const match = obs.match(/\[ORDEN_LAB:([A-Z0-9\-]+)\]/);
        const codigoOrdenado = match ? match[1] : 'LAB-TROP-I';
        const exCatalogo = this.catalogoExamenes.find(e => e.codigoExamen === codigoOrdenado);
        const nombreExamenOrdenado = exCatalogo ? exCatalogo.nombreExamen : codigoOrdenado;

        return {
          key: `TRIAGE:${t.idListaEspera}`,
          idListaEspera: t.idListaEspera,
          pacienteId: t.idPaciente,
          rut: t.rutPaciente,
          nombre: t.nombrePaciente,
          prioridadActual: t.nivelUrgencia,
          estado: t.estado,
          examenOrdenadoCodigo: codigoOrdenado,
          examenOrdenadoNombre: nombreExamenOrdenado,
          etiqueta: `${t.nombrePaciente} (${t.rutPaciente}) — 🧪 Orden Enfermería: ${nombreExamenOrdenado} [${t.nivelUrgencia}]`
        };
      });
  }

  get pacienteSeleccionadoObj(): any {
    const lista = this.candidatosSalaEspera;
    return lista.find(c => c.key === this.pacienteSeleccionadoKey) || lista[0] || null;
  }

  autoseleccionarPacienteInicial(): void {
    const lista = this.candidatosSalaEspera;
    if (lista.length === 0) {
      this.pacienteSeleccionadoKey = '';
      return;
    }
    const existeSeleccionado = lista.some(c => c.key === this.pacienteSeleccionadoKey);
    if (!existeSeleccionado) {
      const elegido = lista[0];
      this.pacienteSeleccionadoKey = elegido.key;
      if (elegido.examenOrdenadoCodigo) {
        this.examenSeleccionadoCodigo = elegido.examenOrdenadoCodigo;
        this.alCambiarExamen();
      }
    }
  }

  alCambiarPacienteSeleccionado(): void {
    const pac = this.pacienteSeleccionadoObj;
    if (pac && pac.examenOrdenadoCodigo) {
      this.examenSeleccionadoCodigo = pac.examenOrdenadoCodigo;
      this.alCambiarExamen();
    }
  }

  alCambiarExamen(): void {
    const ex = this.examenActual;
    if (ex) {
      this.valorMedido = this.esModoPanico ? ex.presetPanico : ex.presetNormal;
    }
  }

  aplicarPresetNormal(): void {
    this.esModoPanico = false;
    const ex = this.examenActual;
    if (ex) {
      this.valorMedido = ex.presetNormal;
    }
  }

  aplicarPresetPanico(): void {
    this.esModoPanico = true;
    const ex = this.examenActual;
    if (ex) {
      this.valorMedido = ex.presetPanico;
    }
  }

  evaluarSiValorActualEsPanico(): boolean {
    const ex = this.examenActual;
    if (!ex) return false;
    const v = Number(this.valorMedido);
    if (ex.codigoExamen === 'LAB-HGB') return v < ex.umbralCritico && v > 0;
    if (ex.codigoExamen === 'LAB-POT-K') return v >= 6.5 || v <= 2.5;
    if (ex.codigoExamen === 'LAB-GLIC') return v >= 450 || (v > 0 && v <= 45);
    return v >= ex.umbralCritico;
  }

  transmitirAlStream(): void {
    if (this.transmitiendo) return;
    const candidatos = this.candidatosSalaEspera;
    const pac = candidatos.find(c => c.key === this.pacienteSeleccionadoKey) || candidatos[0];
    const ex = this.examenActual;

    if (!pac || !ex) return;

    this.transmitiendo = true;
    const esPanico = this.evaluarSiValorActualEsPanico();

    const payload = {
      idListaEspera: pac.idListaEspera,
      pacienteId: pac.pacienteId,
      rut: pac.rut,
      nombrePaciente: pac.nombre,
      codigoExamen: ex.codigoExamen,
      nombreExamen: ex.nombreExamen,
      valorMedido: Number(this.valorMedido),
      unidadMedida: ex.unidadMedida,
      umbralCritico: ex.umbralCritico,
      esValorPanico: esPanico,
      origen: 'ORDEN_TRIAGE_ENFERMERIA',
      tecnologoValidador: this.nombreUsuario || 'TM. Claudia Morales Valenzuela'
    };

    this.streamingService.emitirResultadoLaboratorio(payload).subscribe({
      next: (resp) => {
        this.transmitiendo = false;
        this.ultimoResultadoTransmitido = resp;
        this.cargarHistorialStream();
        this.onResultadoEmitido.emit(resp);
        this.cdr.detectChanges();
      },
      error: () => {
        this.transmitiendo = false;
        this.cdr.detectChanges();
      }
    });
  }

  cargarHistorialStream(): void {
    this.streamingService.obtenerHistorialStream().subscribe({
      next: (data) => {
        this.historialResultados = data?.resultados || [];
        this.historialEscalamientos = data?.escalamientos || [];
        this.cdr.detectChanges();
      },
      error: () => {}
    });
  }

  dispararReplayOffsetCero(): void {
    if (this.ejecutandoReplay) return;
    this.ejecutandoReplay = true;
    this.streamingService.ejecutarReplayOffsetCero().subscribe({
      next: (data) => {
        this.ejecutandoReplay = false;
        this.datosReplay = data;
        this.cdr.detectChanges();
      },
      error: () => {
        this.ejecutandoReplay = false;
        this.cdr.detectChanges();
      }
    });
  }
}
