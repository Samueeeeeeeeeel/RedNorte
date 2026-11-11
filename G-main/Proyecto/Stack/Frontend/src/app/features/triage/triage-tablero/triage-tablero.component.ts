import { Component, Input, Output, EventEmitter, OnChanges, OnInit, OnDestroy, SimpleChanges, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { CatalogoClinicoService, DiagnosticoCIE10, FarmacoCatalogo } from '../../../core/services/catalogo-clinico.service';
import { StreamingHospitalService } from '../../../core/services/streaming-hospital.service';

export interface FarmacoReceta {
  principioActivo: string;
  dosis: string;
  frecuencia: string;
}

@Component({
  selector: 'app-triage-tablero',
  imports: [CommonModule, FormsModule],
  templateUrl: './triage-tablero.component.html',
  styleUrl: './triage-tablero.component.scss'
})
export class TriageTableroComponent implements OnInit, OnChanges, OnDestroy {
  @Input() listaTriage: any[] = [];
  @Input() pacientes: any[] = [];
  @Input() medicos: any[] = [];
  @Input() rolActual: string = 'Administrador';
  @Input() pacienteInicial: any = null;
  @Input() nombreUsuarioActual: string = '';
  @Input() esSuperuser: boolean = false;
  @Input() miBoxAsignado: string = '';

  @Output() onIngresarTriage = new EventEmitter<any>();
  @Output() onIniciarAtencion = new EventEmitter<any>();
  @Output() onDarAlta = new EventEmitter<{ item: any, diagnostico: string, observaciones?: string, indicaciones?: string, farmacos?: FarmacoReceta[] }>();
  @Output() onReasignarAtencion = new EventEmitter<any>();
  @Output() onClasificarTriage = new EventEmitter<{ idListaEspera: number; nivelUrgencia: string; medicoTratante?: string; observaciones?: string }>();
  @Output() onVerFichaPaciente = new EventEmitter<any>();

  verFichaPaciente(item: any) {
    this.onVerFichaPaciente.emit(item);
  }

  filtroUrgenciaTriage: string = 'TODAS';
  busquedaTriage: string = '';
  filtroMedico: 'TODOS' | 'MIS_PACIENTES' | 'DISPONIBLES' = 'TODOS';

  get cantidadMisPacientes(): number {
    if (!this.esMedico || !this.listaTriage) return 0;
    return this.listaTriage.filter(i => this.esMiPaciente(i)).length;
  }

  get cantidadPacientesColegas(): number {
    if (!this.esMedico || !this.listaTriage) return 0;
    return this.listaTriage.filter(i => this.esPacienteDeOtroColega(i)).length;
  }

  get cantidadPacientesGenerales(): number {
    if (!this.esMedico || !this.listaTriage) return 0;
    return this.listaTriage.filter(i => this.esPacienteSinAsignar(i)).length;
  }

  // Modales
  modalTriageAbierto: boolean = false;
  modalAltaAbierto: boolean = false;
  itemSeleccionadoAlta: any = null;

  // Formulario de Ingreso a Triage Renovado (DAU / Triage)
  busquedaPacienteIngreso: string = '';
  pacienteSeleccionadoIngreso: any = null;
  pacientesSugeridosIngreso: any[] = [];
  mostrarDropdownPaciente: boolean = false;
  medicoSolicitadoSeleccionado: string = '';

  // Opciones de Admisión DAU
  ingresaConAcompanante: boolean = false;
  alertaRiesgoInmediato: boolean = false;
  motivosFrecuentesAdmision: string[] = [
    'Dolor agudo / intenso',
    'Caída / Traumatismo',
    'Fiebre / Malestar general',
    'Dificultad respiratoria',
    'Descompensación / Mareos',
    'Consulta médica general',
    'Control de síntomas'
  ];

  nuevoIngresoTriage: any = {
    rutPaciente: '',
    especialidad: 'Medicina General',
    nivelUrgencia: 'ALTA',
    motivoConsulta: '',
    medicoTratante: ''
  };

  constructor(
    public catalogoService: CatalogoClinicoService,
    private streamingService: StreamingHospitalService,
    private cdr: ChangeDetectorRef
  ) {}

  // Estado Reactivo de Streaming LIS (Propuesta 4) y Estado en Vivo de los 20 Boxes (Propuesta 3)
  alertaStreamingLisActiva: any = null;
  idListaEsperaEscaladoReciente: number | null = null;
  estadoBoxesEnVivo: any[] = [];
  boxTriageEnCurso: string | null = null;
  boxUnidadAsignada: string = '';
  private streamSubs: Subscription[] = [];

  ngOnInit(): void {
    this.streamingService.obtenerSnapshotSaturacion().subscribe({
      next: snap => {
        if (snap?.capacidadBoxes?.detalleBoxes) {
          this.estadoBoxesEnVivo = snap.capacidadBoxes.detalleBoxes;
          if (this.modalClasificarAbierto) {
            this.alCambiarTipoBoxDestino(true);
          }
          this.cdr.detectChanges();
        }
      },
      error: () => {}
    });

    this.streamSubs.push(
      this.streamingService.metricasSaturacion$.subscribe(snap => {
        if (snap?.capacidadBoxes?.detalleBoxes) {
          this.estadoBoxesEnVivo = snap.capacidadBoxes.detalleBoxes;
          if (this.modalClasificarAbierto) {
            this.alCambiarTipoBoxDestino(true);
          }
          this.cdr.detectChanges();
        }
      }),
      this.streamingService.alertasPanicoLab$.subscribe(payload => {
        this.procesarAlertaPanicoStreaming(payload);
      }),
      this.streamingService.triageActualizaciones$.subscribe(evento => {
        if (evento?.tipo === 'REORDENAMIENTO_URGENCIA') {
          this.reordenarListaEnVivo(evento);
        }
      })
    );
  }

  ngOnDestroy(): void {
    this.streamSubs.forEach(s => s.unsubscribe());
  }

  procesarAlertaPanicoStreaming(payload: any): void {
    if (!payload) return;
    this.alertaSilenciada = false;
    this.alertaStreamingLisActiva = payload;
    this.emitirBeepAlerta();

    if (payload.triageActualizado) {
      const actualizado = { ...payload.triageActualizado, escaladoPorStreaming: true };
      this.idListaEsperaEscaladoReciente = actualizado.idListaEspera;
      const idx = this.listaTriage.findIndex(
        i => i.idListaEspera === actualizado.idListaEspera || (actualizado.rutPaciente && i.rutPaciente === actualizado.rutPaciente)
      );
      if (idx >= 0) {
        this.listaTriage.splice(idx, 1);
      }
      this.listaTriage = [actualizado, ...this.listaTriage];
    }
    this.cdr.detectChanges();
  }

  reordenarListaEnVivo(evento: any): void {
    const idx = this.listaTriage.findIndex(
      i => (evento.idListaEspera && i.idListaEspera === evento.idListaEspera) ||
           (evento.rutPaciente && i.rutPaciente === evento.rutPaciente)
    );
    if (idx >= 0) {
      const item = {
        ...this.listaTriage[idx],
        nivelUrgencia: 'ALTA',
        estado: this.listaTriage[idx].estado === 'PENDIENTE' ? 'EN_EVALUACION' : this.listaTriage[idx].estado,
        observaciones: `[🚨 TRIAGE C1 - ESCALADO STREAMING LIS: ${evento.hallazgoCritico}] ` + (this.listaTriage[idx].observaciones || ''),
        escaladoPorStreaming: true
      };
      this.idListaEsperaEscaladoReciente = item.idListaEspera;
      const copia = [...this.listaTriage];
      copia.splice(idx, 1);
      this.listaTriage = [item, ...copia];
      this.cdr.detectChanges();
    }
  }

  cerrarAlertaStreamingLis(): void {
    this.alertaStreamingLisActiva = null;
    this.cdr.detectChanges();
  }

  ngOnChanges(changes: SimpleChanges) {
    // Solo auto-abrir modal si explícitamente se derivó un paciente desde el rol de Admisión
    if (changes['pacienteInicial'] && this.pacienteInicial && (this.rolActual === 'Admisión' || this.rolActual === 'ADMISION')) {
      this.abrirModalIngreso(this.pacienteInicial);
    }
    if (changes['listaTriage'] || changes['nombreUsuarioActual'] || changes['rolActual']) {
      this.cdr.detectChanges();
    }
  }

  // Formulario Alta Estructurada
  diagnosticoAlta: string = '';
  busquedaCIE10Alta: string = '';
  cie10SugerenciasAlta: DiagnosticoCIE10[] = [];
  mostrarDropdownCIE10Alta: boolean = false;
  observacionesAlta: string = '';
  farmacosRecetadosAlta: FarmacoReceta[] = [];

  nuevoFarmacoAlta: FarmacoReceta = {
    principioActivo: '',
    dosis: '',
    frecuencia: ''
  };
  farmacoSeleccionadoCatalogo: FarmacoCatalogo | null = null;

  // Estado de Alertas Críticas Shock Room (Flujo 2)
  alertaSilenciada: boolean = false;

  get pacientesCriticosC1(): any[] {
    return this.listaTriage.filter(item => {
      const obs = (item.observaciones || '').toUpperCase();
      const esCritico = obs.includes('C1') || obs.includes('SHOCK ROOM') || obs.includes('REANIMACION');
      const activo = item.estado === 'PENDIENTE' || item.estado === 'EN_EVALUACION' || item.estado === 'EN_ATENCION';
      return (esCritico || item.nivelUrgencia === 'ALTA') && activo;
    });
  }

  silenciarAlerta() {
    this.alertaSilenciada = true;
    this.cdr.detectChanges();
  }

  emitirBeepAlerta() {
    try {
      const audioCtx = new (window.AudioContext || (window as any).webkitAudioContext)();
      const osc = audioCtx.createOscillator();
      const gain = audioCtx.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(880, audioCtx.currentTime);
      osc.frequency.setValueAtTime(440, audioCtx.currentTime + 0.15);
      gain.gain.setValueAtTime(0.15, audioCtx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.01, audioCtx.currentTime + 0.3);
      osc.connect(gain);
      gain.connect(audioCtx.destination);
      osc.start();
      osc.stop(audioCtx.currentTime + 0.3);
    } catch {}
  }

  descargarPdfReceta(idListaEspera: number, rut: string = 'paciente') {
    const token = localStorage.getItem('token_clinica') || '';
    fetch(`${this.catalogoService ? 'http://localhost:8080/api' : '/api'}/triage/${idListaEspera}/receta-pdf`, {
      headers: { 'Authorization': `Bearer ${token}` }
    })
    .then(res => {
      if (!res.ok) throw new Error('No se pudo generar el PDF');
      return res.blob();
    })
    .then(blob => {
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `receta_${rut}_atencion_${idListaEspera}.pdf`;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      window.URL.revokeObjectURL(url);
    })
    .catch(() => {
      alert('Aviso: La receta digital para esta atención no se encuentra disponible.');
    });
  }

  get esEnfermera(): boolean {
    return this.rolActual === 'Enfermera' || this.rolActual === 'ENFERMERA' || this.rolActual === 'ROLE_ENFERMERA';
  }

  get esMedico(): boolean {
    return this.rolActual === 'Médico' || this.rolActual === 'MEDICO' || this.rolActual === 'ROLE_MEDICO';
  }

  get triageFiltrado() {
    return this.listaTriage.filter(item => {
      const cumpleUrgencia = this.filtroUrgenciaTriage === 'TODAS' || item.nivelUrgencia === this.filtroUrgenciaTriage;
      const cumpleBusqueda = !this.busquedaTriage.trim() || 
        item.nombrePaciente?.toLowerCase().includes(this.busquedaTriage.toLowerCase()) ||
        item.rutPaciente?.toLowerCase().includes(this.busquedaTriage.toLowerCase()) ||
        item.especialidad?.toLowerCase().includes(this.busquedaTriage.toLowerCase());
      
      if (!cumpleUrgencia || !cumpleBusqueda) return false;

      // Filtro de propiedad clínica exclusivo para médicos
      if (this.esMedico) {
        if (this.filtroMedico === 'MIS_PACIENTES') {
          return this.esMiPaciente(item);
        } else if (this.filtroMedico === 'DISPONIBLES') {
          return !this.esPacienteDeOtroColega(item);
        }
      }

      return true;
    });
  }

  // ── Filtro Inteligente de Médicos (Soporte Multi-Especialidad) ───
  get medicosFiltradosPorEspecialidad() {
    const esp = this.nuevoIngresoTriage.especialidad;
    if (!this.medicos || this.medicos.length === 0) return [];
    return this.medicos.filter(m => {
      if (!m.estado) return false;
      if (!esp) return true;
      const especialidades = (m.especialidad || 'Medicina General')
        .split(',')
        .map((s: string) => s.trim().toLowerCase());
      return especialidades.includes(esp.toLowerCase());
    });
  }

  alCambiarEspecialidad() {
    if (this.medicoSolicitadoSeleccionado) {
      const med = this.medicos.find(m => m.nombre === this.medicoSolicitadoSeleccionado);
      if (med) {
        const especialidades = (med.especialidad || 'Medicina General')
          .split(',')
          .map((s: string) => s.trim().toLowerCase());
        if (!especialidades.includes(this.nuevoIngresoTriage.especialidad.toLowerCase())) {
          this.medicoSolicitadoSeleccionado = '';
        }
      }
    }
  }

  alCambiarMedicoSolicitado() {
    if (this.medicoSolicitadoSeleccionado) {
      const med = this.medicos.find(m => m.nombre === this.medicoSolicitadoSeleccionado);
      if (med && med.especialidad) {
        const especialidades = med.especialidad
          .split(',')
          .map((s: string) => s.trim());
        if (!especialidades.map((e: string) => e.toLowerCase()).includes(this.nuevoIngresoTriage.especialidad.toLowerCase())) {
          this.nuevoIngresoTriage.especialidad = especialidades[0];
        }
      }
    }
  }

  // ── Buscador Predictivo de Pacientes ──────────────────────────────
  filtrarPacientesIngreso() {
    const termino = this.busquedaPacienteIngreso.toLowerCase().trim();
    if (!termino) {
      this.pacientesSugeridosIngreso = this.pacientes.filter(p => p.estado).slice(0, 10);
    } else {
      this.pacientesSugeridosIngreso = this.pacientes.filter(p => 
        p.estado && (
          p.rut.toLowerCase().includes(termino) || 
          p.nombre.toLowerCase().includes(termino)
        )
      );
    }
    this.mostrarDropdownPaciente = this.pacientesSugeridosIngreso.length > 0;
  }

  cerrarDropdownPacienteConDelay() {
    setTimeout(() => {
      this.mostrarDropdownPaciente = false;
    }, 250);
  }

  seleccionarPacienteIngreso(paciente: any) {
    this.pacienteSeleccionadoIngreso = paciente;
    this.nuevoIngresoTriage.rutPaciente = paciente.rut;
    this.busquedaPacienteIngreso = '';
    this.mostrarDropdownPaciente = false;
  }

  deseleccionarPacienteIngreso() {
    this.pacienteSeleccionadoIngreso = null;
    this.nuevoIngresoTriage.rutPaciente = '';
    this.busquedaPacienteIngreso = '';
  }

  // ── Síntomas Guía Rápidos ─────────────────────────────────────────
  agregarSintomaGuia(sintoma: any) {
    const texto = `[${sintoma.codigoClave}] ${sintoma.nombre}`;
    if (!this.nuevoIngresoTriage.motivoConsulta) {
      this.nuevoIngresoTriage.motivoConsulta = texto;
    } else if (!this.nuevoIngresoTriage.motivoConsulta.includes(texto)) {
      this.nuevoIngresoTriage.motivoConsulta += `, ${texto}`;
    }
  }

  agregarMotivoAdmision(motivo: string) {
    if (!this.nuevoIngresoTriage.motivoConsulta) {
      this.nuevoIngresoTriage.motivoConsulta = motivo;
    } else if (!this.nuevoIngresoTriage.motivoConsulta.includes(motivo)) {
      this.nuevoIngresoTriage.motivoConsulta += `, ${motivo}`;
    }
  }

  abrirModalIngreso(paciente?: any) {
    this.medicoSolicitadoSeleccionado = '';
    this.ingresaConAcompanante = false;
    this.alertaRiesgoInmediato = false;
    if (paciente) {
      this.seleccionarPacienteIngreso(paciente);
    } else {
      this.deseleccionarPacienteIngreso();
    }
    this.nuevoIngresoTriage.especialidad = 'Medicina General';
    this.nuevoIngresoTriage.nivelUrgencia = (this.rolActual === 'Admisión' || this.rolActual === 'ADMISION') ? 'MEDIA' : 'ALTA';
    this.nuevoIngresoTriage.motivoConsulta = '';
    this.modalTriageAbierto = true;
  }

  cerrarModalIngreso() {
    this.modalTriageAbierto = false;
    this.pacienteInicial = null;
    this.deseleccionarPacienteIngreso();
    this.medicoSolicitadoSeleccionado = '';
    this.ingresaConAcompanante = false;
    this.alertaRiesgoInmediato = false;
    this.nuevoIngresoTriage = {
      rutPaciente: '',
      especialidad: 'Medicina General',
      nivelUrgencia: 'ALTA',
      motivoConsulta: '',
      medicoTratante: ''
    };
  }

  submitIngresoTriage() {
    if (!this.nuevoIngresoTriage.rutPaciente) return;
    this.nuevoIngresoTriage.medicoTratante = this.medicoSolicitadoSeleccionado ? this.medicoSolicitadoSeleccionado : null;

    let motivoFinal = this.nuevoIngresoTriage.motivoConsulta ? this.nuevoIngresoTriage.motivoConsulta.trim() : '';
    if (!motivoFinal) {
      motivoFinal = 'Consulta de urgencia espontánea / Ingreso DAU';
    }

    if (this.alertaRiesgoInmediato && !motivoFinal.includes('[ALERTA DE RIESGO]')) {
      motivoFinal = `⚠️ [ALERTA DE RIESGO INMEDIATO] ${motivoFinal}`;
    }
    if (this.ingresaConAcompanante && !motivoFinal.includes('[CON ACOMPAÑANTE]')) {
      motivoFinal = `[CON ACOMPAÑANTE] ${motivoFinal}`;
    }

    const payload = {
      ...this.nuevoIngresoTriage,
      motivoConsulta: motivoFinal,
      nivelUrgencia: (this.rolActual === 'Admisión' || this.rolActual === 'ADMISION') ? 'MEDIA' : this.nuevoIngresoTriage.nivelUrgencia
    };

    this.onIngresarTriage.emit(payload);
    this.cerrarModalIngreso();
  }

  iniciarAtencion(item: any) {
    this.onIniciarAtencion.emit(item);
  }

  normalizarNombre(nombre: string): string {
    if (!nombre) return '';
    return nombre
      .toLowerCase()
      .replace(/^(dr\.|dra\.|dr\(a\)\.|doctor|doctora)\s*/i, '')
      .normalize("NFD").replace(/[\u0300-\u036f]/g, "")
      .replace(/[^a-z0-9\s]/g, '')
      .trim();
  }

  esMiPaciente(item: any): boolean {
    if (!item) return false;
    if (this.rolActual === 'Administrador' || this.rolActual === 'ADMIN' || this.rolActual === 'ROLE_ADMIN') {
      return true;
    }
    if (!this.esMedico) return false;

    const medicoAsignado = (item.medicoTratante || '').trim();
    const miNombre = this.normalizarNombre(this.nombreUsuarioActual || (typeof localStorage !== 'undefined' ? localStorage.getItem('nombre_usuario') : '') || '');

    // 1. Si coincide por nombre de médico tratante
    if (medicoAsignado && 
        !medicoAsignado.toLowerCase().includes('turno') && 
        !medicoAsignado.toLowerCase().includes('sin asignar') &&
        !medicoAsignado.toLowerCase().includes('sin preferencia')) {
      const nombreAsignadoNorm = this.normalizarNombre(medicoAsignado);
      if (miNombre && nombreAsignadoNorm) {
        if (miNombre === nombreAsignadoNorm || miNombre.includes(nombreAsignadoNorm) || nombreAsignadoNorm.includes(miNombre)) {
          return true;
        }
        const misTokens = miNombre.split(/\s+/).filter(t => t.length >= 3);
        const tokensAsignados = nombreAsignadoNorm.split(/\s+/).filter(t => t.length >= 3);
        if (misTokens.some(t => tokensAsignados.includes(t))) {
          return true;
        }
      }
    }

    // 2. Si el paciente está asignado o derivado a mi box de guardia actual
    const boxPaciente = this.obtenerBoxActualPaciente(item);
    if (this.miBoxAsignado && boxPaciente && this.miBoxAsignado.trim().toUpperCase() === boxPaciente.trim().toUpperCase()) {
      return true;
    }

    return false;
  }

  esPacienteDeOtroColega(item: any): boolean {
    if (!item || !this.esMedico) return false;
    const medicoAsignado = (item.medicoTratante || '').trim();

    // Si no tiene médico o es genérico, está en sala de espera disponible
    if (!medicoAsignado || 
        medicoAsignado.toLowerCase().includes('turno') || 
        medicoAsignado.toLowerCase().includes('sin asignar') ||
        medicoAsignado.toLowerCase().includes('sin preferencia')) {
      return false;
    }

    // Si tiene médico asignado y no soy yo
    return !this.esMiPaciente(item);
  }

  esPacienteSinAsignar(item: any): boolean {
    if (!item || !this.esMedico) return false;
    return !this.esMiPaciente(item) && !this.esPacienteDeOtroColega(item);
  }

  puedeDarAlta(item: any): boolean {
    if (!item || item.estado !== 'EN_ATENCION') {
      return false;
    }
    return this.esMiPaciente(item);
  }

  tomarCaso(item: any) {
    this.onReasignarAtencion.emit(item);
  }

  abrirModalAlta(item: any) {
    this.itemSeleccionadoAlta = item;
    this.diagnosticoAlta = '';
    this.busquedaCIE10Alta = '';
    this.cie10SugerenciasAlta = [];
    this.mostrarDropdownCIE10Alta = false;
    this.observacionesAlta = '';
    this.farmacosRecetadosAlta = [];
    this.nuevoFarmacoAlta = { principioActivo: '', dosis: '', frecuencia: '' };
    this.farmacoSeleccionadoCatalogo = null;
    this.modalAltaAbierto = true;
  }

  cerrarModalAlta() {
    this.modalAltaAbierto = false;
    this.itemSeleccionadoAlta = null;
    this.diagnosticoAlta = '';
    this.observacionesAlta = '';
    this.farmacosRecetadosAlta = [];
  }

  // ── Typeahead CIE-10 para Alta ───────────────────────────────────
  filtrarCIE10Alta() {
    this.cie10SugerenciasAlta = this.catalogoService.buscarCIE10(this.busquedaCIE10Alta);
    this.mostrarDropdownCIE10Alta = this.cie10SugerenciasAlta.length > 0;
  }

  cerrarDropdownCIE10AltaConDelay() {
    setTimeout(() => {
      this.mostrarDropdownCIE10Alta = false;
    }, 250);
  }

  seleccionarCIE10Alta(diag: DiagnosticoCIE10) {
    this.diagnosticoAlta = `[${diag.codigo}] ${diag.nombre}`;
    this.busquedaCIE10Alta = '';
    this.cie10SugerenciasAlta = [];
    this.mostrarDropdownCIE10Alta = false;
  }

  // ── Prescripción de Fármacos en Alta ──────────────────────────────
  alCambiarPrincipioActivoAlta() {
    const principio = this.nuevoFarmacoAlta.principioActivo;
    const encontrado = this.catalogoService.vademecum.find(f => f.principioActivo === principio);
    if (encontrado) {
      this.farmacoSeleccionadoCatalogo = encontrado;
      this.nuevoFarmacoAlta.dosis = encontrado.dosisComunes[0] || '';
      this.nuevoFarmacoAlta.frecuencia = encontrado.frecuenciasComunes[0] || '';
    } else {
      this.farmacoSeleccionadoCatalogo = null;
      this.nuevoFarmacoAlta.dosis = '';
      this.nuevoFarmacoAlta.frecuencia = '';
    }
  }

  agregarFarmacoAlta() {
    if (!this.nuevoFarmacoAlta.principioActivo.trim()) return;

    this.farmacosRecetadosAlta.push({
      principioActivo: this.nuevoFarmacoAlta.principioActivo.trim(),
      dosis: this.nuevoFarmacoAlta.dosis.trim() || 'Dosis habitual',
      frecuencia: this.nuevoFarmacoAlta.frecuencia.trim() || 'Cada 24 horas'
    });

    this.nuevoFarmacoAlta = { principioActivo: '', dosis: '', frecuencia: '' };
    this.farmacoSeleccionadoCatalogo = null;
  }

  removerFarmacoAlta(index: number) {
    this.farmacosRecetadosAlta.splice(index, 1);
  }

  // ── Submit Alta ──────────────────────────────────────────────────
  submitAlta() {
    if (!this.itemSeleccionadoAlta || !this.diagnosticoAlta.trim()) return;

    // Si el médico especificó un fármaco en el formulario y no hizo click en el botón + Prescribir, incluirlo automáticamente
    if (this.nuevoFarmacoAlta.principioActivo.trim()) {
      this.farmacosRecetadosAlta.push({
        principioActivo: this.nuevoFarmacoAlta.principioActivo.trim(),
        dosis: this.nuevoFarmacoAlta.dosis.trim() || 'Dosis habitual',
        frecuencia: this.nuevoFarmacoAlta.frecuencia.trim() || 'Según pauta médica'
      });
      this.nuevoFarmacoAlta = { principioActivo: '', dosis: '', frecuencia: '' };
      this.farmacoSeleccionadoCatalogo = null;
    }

    const indicacionesMedicas = this.observacionesAlta.trim() || 'Cumplir reposo relativo y tratamiento farmacológico prescrito.';

    // Formatear observaciones completas con evolución y prescripción estructurada
    let observacionesCompletas = indicacionesMedicas;
    if (this.farmacosRecetadosAlta.length > 0) {
      const recetasStr = this.farmacosRecetadosAlta
        .map(f => `${f.principioActivo} (${f.dosis} - ${f.frecuencia})`)
        .join(', ');
      observacionesCompletas += ' | Prescripción: ' + recetasStr;
    }

    this.onDarAlta.emit({
      item: this.itemSeleccionadoAlta,
      diagnostico: this.diagnosticoAlta.trim(),
      observaciones: observacionesCompletas.trim(),
      indicaciones: indicacionesMedicas,
      farmacos: [...this.farmacosRecetadosAlta]
    });
    this.cerrarModalAlta();
  }

  // ── Modal Clasificación de Enfermera (Renovado & Clínico) ─────────
  modalClasificarAbierto: boolean = false;
  itemClasificar: any = null;
  
  signosVitales = {
    paSistolica: '',
    paDiastolica: '',
    fc: '',
    fr: '',
    spo2: '',
    temp: '',
    hgt: '',
    eva: 0
  };

  categoriaManchester: 'C1' | 'C2' | 'C3' | 'C4' | 'C5' = 'C3';
  boxDestino: string = 'Box General';
  
  hallazgosDisponibles: string[] = [
    'Consciente y orientado (Glasgow 15/15)',
    'Vía aérea permeable sin ruidos agregados',
    'Dificultad respiratoria / Tiraje intercostal',
    'Dolor torácico opresivo / irradiado',
    'Compromiso de conciencia / Somnoliento',
    'Palidez mucocutánea / Diaforesis fría',
    'Náuseas / Vómitos activos',
    'Herida abierta / Hemorragia controlada',
    'Reacción cutánea / Prurito agudo',
    'Movilidad conservada / Sin déficit motor'
  ];
  hallazgosSeleccionados: string[] = [];

  examenLabSolicitado: string = 'LAB-TROP-I';
  catalogoExamenesLab = [
    { codigo: 'NINGUNO', nombre: 'Sin orden de laboratorio', subtitulo: 'Derivación directa a box médico sin muestra previa' },
    { codigo: 'LAB-TROP-I', nombre: 'Troponina I Ultrasensible', subtitulo: 'Biomarcador Cardíaco · Sospecha IAM / Dolor Torácico' },
    { codigo: 'LAB-LACT', nombre: 'Lactato Arterial en Sangre', subtitulo: 'Perfusión Tisular · Sospecha Sepsis / Fiebre / Shock' },
    { codigo: 'LAB-POT-K', nombre: 'Potasio Plasmático (Kalemia)', subtitulo: 'Electrolitos · Riesgo Arritmia / Compromiso Renal' },
    { codigo: 'LAB-HGB', nombre: 'Hemoglobina Sérica', subtitulo: 'Hematología · Sospecha Anemia Severa / Hemorragia' },
    { codigo: 'LAB-GLIC', nombre: 'Glicemia Venosa de Urgencia', subtitulo: 'Metabólico · Cetoacidosis / Descompensación Diabética' }
  ];

  destinosBoxDisponibles = [
    { nombre: 'Box de Reanimación (Shock Room)', icono: '🚨', subtitulo: 'Soporte Vital Crítico', codigo: 'REANIMACION' },
    { nombre: 'Box Urgencia Adulto', icono: '🩺', subtitulo: 'Atención Adultos', codigo: 'URGENCIA_ADULTO' },
    { nombre: 'Box Urgencia Infantil', icono: '👶', subtitulo: 'Pediatría de Urgencia', codigo: 'URGENCIA_INFANTIL' },
    { nombre: 'Box de Procedimientos / Curaciones', icono: '🩹', subtitulo: 'Curaciones y Suturas', codigo: 'PROCEDIMIENTOS' },
    { nombre: 'Box Consulta Rápida', icono: '📋', subtitulo: 'Fast-Track / C4-C5', codigo: 'CONSULTA_RAPIDA' },
    { nombre: 'Box General', icono: '🏢', subtitulo: 'Atención General', codigo: 'GENERAL' }
  ];

  formaClasificar = {
    nivelUrgencia: 'MEDIA',
    medicoTratante: '',
    observaciones: ''
  };

  abrirModalClasificar(item: any) {
    this.itemClasificar = item;
    
    // Respetar "Sin preferencia / Cualquier médico de turno disponible" ('') a menos que Admisión ya haya solicitado un médico específico
    const medicoInicial = (item.medicoTratante && !item.medicoTratante.toLowerCase().includes('turno') && !item.medicoTratante.toLowerCase().includes('sin preferencia'))
      ? item.medicoTratante
      : '';

    // Configuración inicial basada en urgencia previa o por defecto
    const nivelInicial = item.nivelUrgencia || 'MEDIA';
    this.formaClasificar = {
      nivelUrgencia: nivelInicial,
      medicoTratante: medicoInicial,
      observaciones: ''
    };

    if (nivelInicial === 'ALTA') {
      this.categoriaManchester = 'C2';
      this.boxDestino = 'Box Urgencia Adulto';
    } else if (nivelInicial === 'BAJA') {
      this.categoriaManchester = 'C4';
      this.boxDestino = 'Box Consulta Rápida';
    } else {
      this.categoriaManchester = 'C3';
      this.boxDestino = 'Box Urgencia Adulto';
    }

    this.signosVitales = {
      paSistolica: '',
      paDiastolica: '',
      fc: '',
      fr: '',
      spo2: '',
      temp: '',
      hgt: '',
      eva: 0
    };
    this.hallazgosSeleccionados = [];

    // Sugerencia inteligente de examen según motivo de ingreso
    const motivo = (item.motivoConsulta || '').toLowerCase();
    if (motivo.includes('fiebre') || motivo.includes('infecc')) {
      this.examenLabSolicitado = 'LAB-LACT';
    } else if (motivo.includes('herida') || motivo.includes('sangr') || motivo.includes('palidez')) {
      this.examenLabSolicitado = 'LAB-HGB';
      this.boxDestino = 'Box de Procedimientos / Curaciones';
    } else if (motivo.includes('glicemia') || motivo.includes('diabet') || motivo.includes('mareo')) {
      this.examenLabSolicitado = 'LAB-GLIC';
    } else {
      this.examenLabSolicitado = 'LAB-TROP-I';
    }

    this.alCambiarTipoBoxDestino();
    this.modalClasificarAbierto = true;

    // Ocupar Box de Evaluación de Enfermería (BOX-TRIAGE-01 / 02) en el Monitor Operativo en Vivo
    this.streamingService.gestionarBoxTriageEnfermeria(
      'INICIAR_EVALUACION',
      item.rutPaciente || '',
      item.nombrePaciente || 'Paciente',
      this.nombreUsuarioActual || 'Enfermera Triage'
    ).subscribe({
      next: res => {
        this.boxTriageEnCurso = res?.boxTriageAsignado || 'BOX-TRIAGE-01';
        if (res?.snapshot?.capacidadBoxes?.detalleBoxes) {
          this.estadoBoxesEnVivo = res.snapshot.capacidadBoxes.detalleBoxes;
          this.alCambiarTipoBoxDestino(true);
        }
        this.cdr.detectChanges();
      },
      error: () => {
        this.boxTriageEnCurso = 'BOX-TRIAGE-01';
      }
    });
  }

  cerrarModalClasificar(fueConfirmado: boolean = false) {
    if (!fueConfirmado && this.itemClasificar) {
      this.streamingService.gestionarBoxTriageEnfermeria(
        'CANCELAR_EVALUACION',
        this.itemClasificar.rutPaciente || '',
        this.itemClasificar.nombrePaciente || 'Paciente',
        this.nombreUsuarioActual || 'Enfermera Triage'
      ).subscribe({ error: () => {} });
    }
    this.modalClasificarAbierto = false;
    this.itemClasificar = null;
    this.boxTriageEnCurso = null;
    this.boxUnidadAsignada = '';
    this.formaClasificar = { nivelUrgencia: 'MEDIA', medicoTratante: '', observaciones: '' };
    this.hallazgosSeleccionados = [];
    this.examenLabSolicitado = 'LAB-TROP-I';
  }

  seleccionarManchester(cat: 'C1' | 'C2' | 'C3' | 'C4' | 'C5') {
    this.categoriaManchester = cat;
    if (cat === 'C1' || cat === 'C2') {
      this.formaClasificar.nivelUrgencia = 'ALTA';
      if (cat === 'C1') this.boxDestino = 'Box de Reanimación (Shock Room)';
      else this.boxDestino = 'Box Urgencia Adulto';
    } else if (cat === 'C3') {
      this.formaClasificar.nivelUrgencia = 'MEDIA';
      this.boxDestino = 'Box Urgencia Adulto';
    } else {
      this.formaClasificar.nivelUrgencia = 'BAJA';
      this.boxDestino = 'Box Consulta Rápida';
    }
    this.alCambiarTipoBoxDestino();
  }

  mapearNombreATipoBox(nombreBox: string): string {
    const n = (nombreBox || '').toUpperCase();
    if (n.includes('REANIMACIÓN') || n.includes('REANIMACION') || n.includes('SHOCK')) return 'REANIMACION';
    if (n.includes('ADULTO')) return 'URGENCIA_ADULTO';
    if (n.includes('INFANTIL')) return 'URGENCIA_INFANTIL';
    if (n.includes('PROCEDIMIENTOS') || n.includes('CURACIONES')) return 'PROCEDIMIENTOS';
    if (n.includes('RÁPIDA') || n.includes('RAPIDA')) return 'CONSULTA_RAPIDA';
    return 'GENERAL';
  }

  obtenerBoxesHabilitadosPorDestino(nombreDestino?: string): any[] {
    const tipo = this.mapearNombreATipoBox(nombreDestino || this.boxDestino);
    return (this.estadoBoxesEnVivo || []).filter(b => {
      if (b.tipo !== tipo || b.ocupado) return false;
      // Reanimación (Shock Room C1) siempre está disponible para soporte vital crítico
      if (tipo === 'REANIMACION') return true;
      // Los demás boxes clínicos SOLO están disponibles si tienen un médico de guardia activo asignado
      return b.tieneMedicoAsignado && !!b.medicoDeTurno;
    });
  }

  obtenerResumenCuposPorDestino(nombreDestino: string): string {
    const tipo = this.mapearNombreATipoBox(nombreDestino);
    const todos = (this.estadoBoxesEnVivo || []).filter(b => b.tipo === tipo);
    if (todos.length === 0) return '';
    const habilitados = this.obtenerBoxesHabilitadosPorDestino(nombreDestino);
    const libres = habilitados.length;
    return libres > 0
      ? `(${libres}/${todos.length} con médico)`
      : `(0/${todos.length} disponibles — Sin médico)`;
  }

  obtenerInfoCupos(nombreDestino: string): { libres: number; totales: number; disponible: boolean } {
    const tipo = this.mapearNombreATipoBox(nombreDestino);
    const todos = (this.estadoBoxesEnVivo || []).filter(b => b.tipo === tipo);
    const habilitados = this.obtenerBoxesHabilitadosPorDestino(nombreDestino);
    const libres = habilitados.length;
    return {
      libres,
      totales: todos.length,
      disponible: libres > 0
    };
  }

  seleccionarDestinoBox(nombre: string): void {
    this.boxDestino = nombre;
    this.alCambiarTipoBoxDestino();
  }

  seleccionarUnidadEspecifica(boxId: string): void {
    this.boxUnidadAsignada = boxId;
    const b = (this.estadoBoxesEnVivo || []).find(x => x.boxId === boxId);
    if (b && (b.tieneMedicoAsignado || b.medicoDeTurno)) {
      this.formaClasificar.medicoTratante = b.medicoDeTurno || b.medicoAsignado || '';
    }
  }

  alCambiarTipoBoxDestino(preservarSeleccionSiSigueLibre: boolean = false) {
    const habilitados = this.obtenerBoxesHabilitadosPorDestino(this.boxDestino);
    if (preservarSeleccionSiSigueLibre && this.boxUnidadAsignada) {
      const sigueLibre = habilitados.some(b => b.boxId === this.boxUnidadAsignada);
      if (sigueLibre) return;
    }
    this.boxUnidadAsignada = habilitados.length > 0 ? habilitados[0].boxId : '';
    if (this.boxUnidadAsignada) {
      const b = habilitados.find(x => x.boxId === this.boxUnidadAsignada);
      if (b && (b.tieneMedicoAsignado || b.medicoDeTurno)) {
        this.formaClasificar.medicoTratante = b.medicoDeTurno || b.medicoAsignado || '';
      }
    } else {
      this.formaClasificar.medicoTratante = '';
    }
  }

  obtenerBoxActualPaciente(item: any): string | null {
    const obs = item?.observaciones || '';
    const match = obs.match(/\[BOX_ID:([^\]]+)\]/);
    if (match && match[1]) return match[1].trim();
    const enMonitor = (this.estadoBoxesEnVivo || []).find(
      b => b.ocupado && item?.rutPaciente && b.rutPaciente === item.rutPaciente && b.tipo !== 'TRIAGE_ENFERMERIA'
    );
    return enMonitor ? enMonitor.boxId : null;
  }

  obtenerTipoBoxRequeridoTexto(item: any): string {
    const obs = item?.observaciones || '';
    const matchTriage = obs.match(/\[TRIAGE\s+C[1-5]\s*-\s*([^\]]+)\]/);
    if (matchTriage && matchTriage[1]) return matchTriage[1].trim();
    if (obs.includes('REANIMACION') || obs.includes('SHOCK ROOM')) return 'Box de Reanimación (Shock Room)';
    if (obs.includes('URGENCIA_ADULTO')) return 'Box Urgencia Adulto';
    if (obs.includes('URGENCIA_INFANTIL')) return 'Box Urgencia Infantil';
    if (obs.includes('PROCEDIMIENTOS')) return 'Box de Procedimientos / Curaciones';
    if (obs.includes('CONSULTA_RAPIDA')) return 'Box Consulta Rápida';
    return 'Box General';
  }

  obtenerPrimerBoxLibreParaItem(item: any): any | null {
    const nombreDestino = this.obtenerTipoBoxRequeridoTexto(item);
    const habilitados = this.obtenerBoxesHabilitadosPorDestino(nombreDestino);
    return habilitados.length > 0 ? habilitados[0] : null;
  }

  setNivelDolorEVA(nivel: number) {
    this.signosVitales.eva = nivel;
    if (nivel >= 8 && (this.categoriaManchester === 'C4' || this.categoriaManchester === 'C5')) {
      this.seleccionarManchester('C3');
    }
  }

  toggleHallazgo(h: string) {
    const idx = this.hallazgosSeleccionados.indexOf(h);
    if (idx >= 0) {
      this.hallazgosSeleccionados.splice(idx, 1);
    } else {
      this.hallazgosSeleccionados.push(h);
      if (h.includes('Dolor torácico')) this.examenLabSolicitado = 'LAB-TROP-I';
      else if (h.includes('Dificultad respiratoria')) this.examenLabSolicitado = 'LAB-LACT';
      else if (h.includes('Herida abierta') || h.includes('Palidez')) {
        this.examenLabSolicitado = 'LAB-HGB';
        this.boxDestino = 'Box de Procedimientos / Curaciones';
        this.alCambiarTipoBoxDestino();
      }
      else if (h.includes('Compromiso de conciencia')) this.examenLabSolicitado = 'LAB-GLIC';
    }
  }

  // Métodos de evaluación de estado de signos vitales
  getEstadoPA(): { texto: string; clase: string } {
    const sis = parseInt(this.signosVitales.paSistolica, 10);
    const dia = parseInt(this.signosVitales.paDiastolica, 10);
    if (isNaN(sis) || isNaN(dia)) return { texto: 'No registrado', clase: 'neutral' };
    if (sis >= 180 || dia >= 110) return { texto: 'Crisis Hipertensiva', clase: 'critico' };
    if (sis >= 140 || dia >= 90) return { texto: 'HTA Etapa 1-2', clase: 'alerta' };
    if (sis < 90 || dia < 60) return { texto: 'Hipotensión', clase: 'alerta' };
    return { texto: 'Normotenso', clase: 'normal' };
  }

  getEstadoFC(): { texto: string; clase: string } {
    const fc = parseInt(this.signosVitales.fc, 10);
    if (isNaN(fc)) return { texto: 'No registrado', clase: 'neutral' };
    if (fc > 130) return { texto: 'Taquicardia Severa', clase: 'critico' };
    if (fc > 100) return { texto: 'Taquicardia Leve', clase: 'alerta' };
    if (fc < 50) return { texto: 'Bradicardia', clase: 'alerta' };
    return { texto: 'Normocárdico', clase: 'normal' };
  }

  getEstadoSpO2(): { texto: string; clase: string } {
    const spo2 = parseInt(this.signosVitales.spo2, 10);
    if (isNaN(spo2)) return { texto: 'No registrado', clase: 'neutral' };
    if (spo2 < 90) return { texto: 'Hipoxemia Severa', clase: 'critico' };
    if (spo2 < 95) return { texto: 'Hipoxemia Moderada', clase: 'alerta' };
    return { texto: 'Adecuada', clase: 'normal' };
  }

  getEstadoTemp(): { texto: string; clase: string } {
    const temp = parseFloat(this.signosVitales.temp);
    if (isNaN(temp)) return { texto: 'No registrado', clase: 'neutral' };
    if (temp >= 38.5) return { texto: 'Fiebre Alta', clase: 'critico' };
    if (temp >= 37.8) return { texto: 'Fiebre', clase: 'alerta' };
    if (temp >= 37.3) return { texto: 'Subfebril', clase: 'alerta' };
    if (temp < 35.5) return { texto: 'Hipotermia', clase: 'alerta' };
    return { texto: 'Afebril', clase: 'normal' };
  }

  submitClasificar() {
    if (!this.itemClasificar) return;

    // Compilación estructurada de la evaluación clínica de enfermería
    const v = this.signosVitales;
    const partesVitales: string[] = [];
    if (v.paSistolica && v.paDiastolica) partesVitales.push(`PA: ${v.paSistolica}/${v.paDiastolica} mmHg`);
    if (v.fc) partesVitales.push(`FC: ${v.fc} lpm`);
    if (v.fr) partesVitales.push(`FR: ${v.fr} rpm`);
    if (v.spo2) partesVitales.push(`SpO2: ${v.spo2}%`);
    if (v.temp) partesVitales.push(`T°: ${v.temp}°C`);
    if (v.hgt) partesVitales.push(`HGT: ${v.hgt} mg/dL`);
    if (v.eva > 0) partesVitales.push(`EVA Dolor: ${v.eva}/10`);

    const tipoCodigo = this.mapearNombreATipoBox(this.boxDestino);
    const tagBoxAsignacion = this.boxUnidadAsignada
      ? `[BOX_ID:${this.boxUnidadAsignada}]`
      : `[BOX_PENDIENTE:${tipoCodigo}]`;
    const nombreEnfermera = (this.nombreUsuarioActual || (typeof localStorage !== 'undefined' ? localStorage.getItem('nombre_usuario') : '') || '').trim();
    const tagEnfermera = nombreEnfermera ? `[ENFERMERA:${nombreEnfermera}]` : '';

    const encabezado = `[TRIAGE ${this.categoriaManchester} - ${this.boxDestino}]`;
    const vitalesStr = partesVitales.length > 0 ? `VITALES: ${partesVitales.join(', ')}` : '';
    const hallazgosStr = this.hallazgosSeleccionados.length > 0 ? `HALLAZGOS: ${this.hallazgosSeleccionados.join('; ')}` : '';
    const ordenLabStr = (this.examenLabSolicitado && this.examenLabSolicitado !== 'NINGUNO')
      ? `[ORDEN_LAB:${this.examenLabSolicitado}]`
      : '';
    const notaLibre = this.formaClasificar.observaciones.trim() ? `OBS: ${this.formaClasificar.observaciones.trim()}` : '';

    const observacionFinal = [tagBoxAsignacion, tagEnfermera, encabezado, ordenLabStr, vitalesStr, hallazgosStr, notaLibre]
      .filter(Boolean)
      .join(' | ');

    this.onClasificarTriage.emit({
      idListaEspera: this.itemClasificar.idListaEspera,
      nivelUrgencia: this.formaClasificar.nivelUrgencia,
      medicoTratante: this.formaClasificar.medicoTratante || undefined,
      observaciones: observacionFinal || undefined
    });
    this.cerrarModalClasificar(true);
  }
}
