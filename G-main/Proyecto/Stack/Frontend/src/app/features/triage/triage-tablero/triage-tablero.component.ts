import { Component, Input, Output, EventEmitter, OnChanges, SimpleChanges } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { CatalogoClinicoService, DiagnosticoCIE10, FarmacoCatalogo } from '../../../core/services/catalogo-clinico.service';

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
export class TriageTableroComponent implements OnChanges {
  @Input() listaTriage: any[] = [];
  @Input() pacientes: any[] = [];
  @Input() medicos: any[] = [];
  @Input() rolActual: string = 'Administrador';
  @Input() pacienteInicial: any = null;
  @Input() nombreUsuarioActual: string = '';

  @Output() onIngresarTriage = new EventEmitter<any>();
  @Output() onIniciarAtencion = new EventEmitter<any>();
  @Output() onDarAlta = new EventEmitter<{ item: any, diagnostico: string, observaciones?: string }>();
  @Output() onClasificarTriage = new EventEmitter<{ idListaEspera: number; nivelUrgencia: string; medicoTratante?: string; observaciones?: string; especialidad?: string }>();

  filtroUrgenciaTriage: string = 'TODAS';
  busquedaTriage: string = '';

  // Modales
  modalTriageAbierto: boolean = false;
  modalAltaAbierto: boolean = false;
  itemSeleccionadoAlta: any = null;

  // Modal Clasificacion Enfermera
  modalClasificarAbierto: boolean = false;
  itemClasificar: any = null;
  formaClasificar = {
    especialidad: 'Medicina General',
    nivelUrgencia: 'MEDIA',
    escalaTriage: 'C2',
    presionArterial: '',
    frecuenciaCardiaca: null as number | null,
    temperatura: null as number | null,
    saturacionOxigeno: null as number | null,
    medicoTratante: '',
    observaciones: ''
  };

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

  ngOnChanges(changes: SimpleChanges) {
    if (changes['pacienteInicial'] && this.pacienteInicial) {
      this.abrirModalIngreso(this.pacienteInicial);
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

  constructor(public catalogoService: CatalogoClinicoService) {}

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
        
      let cumpleMedico = true;
      if (this.rolActual === 'Médico' || this.rolActual === 'MEDICO') {
        const nombreMedico = (this.nombreUsuarioActual || localStorage.getItem('nombre_usuario') || '').trim().toLowerCase();
        const medicoAsignado = (item.medicoTratante || '').trim().toLowerCase();
        
        // Si no hay médico asignado o no coincide exactamente, no se muestra a este médico.
        if (!medicoAsignado || (!medicoAsignado.includes(nombreMedico) && !nombreMedico.includes(medicoAsignado))) {
          cumpleMedico = false;
        }
      }

      return cumpleUrgencia && cumpleBusqueda && cumpleMedico;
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

  // Filtro de médicos para la ventana de Clasificación (Enfermera)
  get medicosFiltradosPorEspecialidadClasificacion() {
    const esp = this.formaClasificar?.especialidad || 'Medicina General';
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

    // Formatear observaciones completas con evolución y prescripción estructurada
    let observacionesCompletas = '';
    if (this.observacionesAlta.trim()) {
      observacionesCompletas += this.observacionesAlta.trim();
    }

    if (this.farmacosRecetadosAlta.length > 0) {
      const recetasStr = this.farmacosRecetadosAlta
        .map(f => `${f.principioActivo} (${f.dosis} - ${f.frecuencia})`)
        .join(', ');
      
      if (observacionesCompletas) {
        observacionesCompletas += ' | Prescripción: ' + recetasStr;
      } else {
        observacionesCompletas = 'Prescripción: ' + recetasStr;
      }
    }

    this.onDarAlta.emit({
      item: this.itemSeleccionadoAlta,
      diagnostico: this.diagnosticoAlta.trim(),
      observaciones: observacionesCompletas.trim()
    });
    this.cerrarModalAlta();
  }

  // ── Modal Clasificación de Enfermera ──────────────────────────────
  abrirModalClasificar(item: any) {
    this.itemClasificar = item;
    this.formaClasificar = {
      especialidad: item.especialidad || 'Medicina General',
      nivelUrgencia: item.nivelUrgencia || 'MEDIA',
      escalaTriage: item.escalaTriage || 'C2',
      presionArterial: item.presionArterial || '',
      frecuenciaCardiaca: item.frecuenciaCardiaca || null,
      temperatura: item.temperatura || null,
      saturacionOxigeno: item.saturacionOxigeno || null,
      medicoTratante: item.medicoTratante || '',
      observaciones: ''
    };
    this.modalClasificarAbierto = true;
  }

  cerrarModalClasificar() {
    this.modalClasificarAbierto = false;
    this.itemClasificar = null;
    this.formaClasificar = {
      especialidad: 'Medicina General',
      nivelUrgencia: 'MEDIA',
      escalaTriage: 'C2',
      presionArterial: '',
      frecuenciaCardiaca: null,
      temperatura: null,
      saturacionOxigeno: null,
      medicoTratante: '',
      observaciones: ''
    };
  }

  submitClasificar() {
    if (!this.itemClasificar) return;

    let signosVitalesStr = '';
    const partes: string[] = [];
    if (this.formaClasificar.presionArterial?.trim()) partes.push(`PA: ${this.formaClasificar.presionArterial.trim()} mmHg`);
    if (this.formaClasificar.frecuenciaCardiaca) partes.push(`FC: ${this.formaClasificar.frecuenciaCardiaca} lpm`);
    if (this.formaClasificar.temperatura) partes.push(`T°: ${this.formaClasificar.temperatura} °C`);
    if (this.formaClasificar.saturacionOxigeno) partes.push(`SpO2: ${this.formaClasificar.saturacionOxigeno}%`);
    if (partes.length > 0) {
      signosVitalesStr = `[Signos Vitales: ${partes.join(', ')}]`;
    }

    let observacionesFinal = (this.formaClasificar.observaciones || '').trim();
    if (signosVitalesStr) {
      observacionesFinal = observacionesFinal ? `${signosVitalesStr} ${observacionesFinal}` : signosVitalesStr;
    }

    this.onClasificarTriage.emit({
      idListaEspera: this.itemClasificar.idListaEspera,
      nivelUrgencia: this.formaClasificar.nivelUrgencia,
      medicoTratante: this.formaClasificar.medicoTratante,
      observaciones: observacionesFinal || undefined,
      especialidad: this.formaClasificar.especialidad
    });
    this.cerrarModalClasificar();
  }
}
