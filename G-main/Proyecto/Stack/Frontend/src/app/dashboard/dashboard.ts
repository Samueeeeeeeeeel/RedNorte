import { Component, OnInit, ChangeDetectorRef, HostListener } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize, timeout } from 'rxjs';

// Core Services
import { PacienteService } from '../core/services/paciente.service';
import { TriageService } from '../core/services/triage.service';
import { FirebaseUserService } from '../core/services/firebase-user.service';
import { RealtimeSyncService } from '../core/services/realtime-sync.service';

// Modular Feature Components
import { PacienteListaComponent } from '../features/pacientes/paciente-lista/paciente-lista.component';
import { PacienteDetalleComponent } from '../features/pacientes/paciente-detalle/paciente-detalle.component';
import { PacienteRegistroComponent } from '../features/pacientes/paciente-registro/paciente-registro.component';
import { TriageTableroComponent } from '../features/triage/triage-tablero/triage-tablero.component';
import { ReportesClinicosComponent } from '../features/reportes/reportes-clinicos/reportes-clinicos.component';
import { FarmaciaTableroComponent } from '../features/farmacia/farmacia-tablero/farmacia-tablero.component';
import { AuditoriaVisorComponent } from '../features/admin/auditoria-visor/auditoria-visor.component';
import { PortalPacienteComponent } from '../features/pacientes/portal-paciente/portal-paciente.component';
import { UniversalClockComponent } from '../core/components/universal-clock/universal-clock.component';
import { LaboratorioEmisorComponent } from '../features/laboratorio/laboratorio-emisor/laboratorio-emisor.component';
import { DashboardSaturacionComponent } from '../features/saturacion/dashboard-saturacion/dashboard-saturacion.component';
import { StreamingHospitalService } from '../core/services/streaming-hospital.service';

@Component({
  selector: 'app-dashboard',
  imports: [
    CommonModule,
    FormsModule,
    PacienteListaComponent,
    PacienteDetalleComponent,
    PacienteRegistroComponent,
    TriageTableroComponent,
    ReportesClinicosComponent,
    FarmaciaTableroComponent,
    AuditoriaVisorComponent,
    PortalPacienteComponent,
    UniversalClockComponent,
    LaboratorioEmisorComponent,
    DashboardSaturacionComponent
  ],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss'
})
export class Dashboard implements OnInit {
  rolActual: string = 'Administrador';
  vistaActual: 'listado' | 'registro' | 'detalle' | 'triage' | 'reportes' | 'farmacia' | 'auditoria' | 'paciente' | 'laboratorio' | 'saturacion' = 'listado';
  esSuperuser: boolean = false;
  rolesDisponibles: string[] = ['Administrador', 'Médico', 'Enfermera', 'Admisión', 'Farmacia', 'Laboratorio', 'Paciente'];
  modoKioskTv: boolean = false;
  alertaGlobalPanicoLis: any = null;

  pacientes: any[] = [];
  medicos: any[] = [];
  personalAdmision: any[] = [];
  enfermeras: any[] = [];
  farmaceuticos: any[] = [];
  pacienteSeleccionado: any = null;
  pacienteParaDerivacion: any = null;
  vistaOrigen: 'listado' | 'triage' | 'reportes' | 'farmacia' | 'auditoria' | 'paciente' = 'listado';

  listaTriage: any[] = [];
  historialTriage: any[] = [];
  reportesData: any = {
    totalEnEspera: 0,
    totalEnAtencion: 0,
    totalAtendidos: 0,
    tiempoPromedioEsperaMinutos: 0,
    distribucionPorUrgencia: {},
    distribucionPorPrevision: {}
  };

  nombreUsuario: string = '';
  registroEnProceso = false;
  mensajeExito: string = '';
  mensajeError: string = '';
  menuMovilAbierto: boolean = false;

  // Box de Guardia del Médico
  miBoxAsignado: string = '';
  boxesClinicosDisponibles: any[] = [];

  // Buscador Global Omnibox
  busquedaGlobal: string = '';
  busquedaGlobalAbierta: boolean = false;

  // Estado del Modal "Gestionar tu Cuenta"
  modalGestionCuentaAbierto: boolean = false;
  modalCambioEstadoAbierto: boolean = false;
  pacienteCambioEstado: any = null;
  guardandoPass: boolean = false;
  errorCambioPass: string = '';
  formPassword = {
    actual: '',
    nueva: '',
    confirmacion: ''
  };

  @HostListener('document:keydown.escape')
  onEscapePress() {
    this.busquedaGlobalAbierta = false;
  }

  constructor(
    private pacienteService: PacienteService,
    private triageService: TriageService,
    private firebaseUserService: FirebaseUserService,
    private realtimeSyncService: RealtimeSyncService,
    private streamingHospitalService: StreamingHospitalService,
    private router: Router,
    private cdr: ChangeDetectorRef
  ) { }

  ngOnInit(): void {
    const rolGuardado = localStorage.getItem('portalSeleccionado');
    if (rolGuardado) {
      this.rolActual = rolGuardado;
    }
    const nombreGuardado = localStorage.getItem('nombre_usuario');
    if (nombreGuardado) {
      this.nombreUsuario = nombreGuardado;
    }

    // Detectar si el usuario tiene privilegios de Superuser / Multirol
    const rolesStr = localStorage.getItem('user_roles');
    if (rolesStr) {
      try {
        const rolesArr: string[] = JSON.parse(rolesStr);
        this.esSuperuser = rolesArr.some(r => r.includes('ADMIN')) || rolesArr.length >= 3;
        const soloPaciente = rolesArr.length > 0 && rolesArr.every(r => r.toUpperCase().includes('PACIENTE'));
        if (soloPaciente) {
          this.rolActual = 'Paciente';
        }
      } catch {
        this.esSuperuser = this.rolActual === 'Administrador';
      }
    } else {
      this.esSuperuser = this.rolActual === 'Administrador';
    }

    if (this.rolActual !== 'Paciente') {
      this.cargarPacientes();
      this.cargarReportes();
      this.cargarMedicos();
    }
    // Cargar triage para Admision, Enfermera y Medico
    if (this.rolActual !== 'Administrador' && this.rolActual !== 'Paciente') {
      this.cargarTriage();
    }
    if (this.rolActual === 'Médico') {
      this.iniciarBoxMedico();
    }
    if (this.rolActual === 'Administrador') {
      this.cargarUsuariosAdmin();
    }
    // La enfermera siempre entra en vista triage, Farmacia en farmacia, Laboratorio en laboratorio, Paciente en paciente
    if (this.rolActual === 'Enfermera') {
      this.vistaActual = 'triage';
    } else if (this.rolActual === 'Farmacia') {
      this.vistaActual = 'farmacia';
    } else if (this.rolActual === 'Laboratorio') {
      this.vistaActual = 'laboratorio';
      this.cargarTriage();
    } else if (this.rolActual === 'Paciente') {
      this.vistaActual = 'paciente';
    }

    // Suscripción a RabbitMQ Streams vía STOMP WebSocket (/api/ws-rednorte)
    this.streamingHospitalService.alertasPanicoLab$.subscribe(alerta => {
      if (this.rolActual !== 'Paciente') {
        this.alertaGlobalPanicoLis = alerta;
        this.cargarTriage();
        this.cargarReportes();
        this.cdr.detectChanges();
      }
    });

    this.streamingHospitalService.triageActualizaciones$.subscribe(() => {
      if (this.rolActual !== 'Paciente') {
        this.cargarTriage();
      }
    });

    // Suscripción al Monitor de Boxes en Tiempo Real para sincronizar Boxes de Médicos
    this.streamingHospitalService.metricasSaturacion$.subscribe(snap => {
      if (snap?.capacidadBoxes?.detalleBoxes) {
        this.boxesClinicosDisponibles = snap.capacidadBoxes.detalleBoxes.filter(
          (b: any) => b.tipo !== 'TRIAGE_ENFERMERIA'
        );
        // Si el médico tiene un box asignado y el snapshot indica que fue tomado por otro colega, desasignarlo localmente
        if (this.miBoxAsignado && this.rolActual === 'Médico') {
          const miBoxObj = snap.capacidadBoxes.detalleBoxes.find((b: any) => b.boxId === this.miBoxAsignado);
          if (miBoxObj && this.estaBoxOcupadoPorOtroColega(miBoxObj)) {
            this.miBoxAsignado = '';
            localStorage.removeItem('mi_box_urgencia');
            this.mostrarError(`El box ${miBoxObj.boxId} ahora está ocupado por ${miBoxObj.medicoDeTurno}. Por favor selecciona otro box.`);
          }
        }
        this.cdr.detectChanges();
      }
    });

    // Suscripción a Firebase RTDB para recarga automática
    this.realtimeSyncService.triageUpdates$.subscribe(() => {
      if (this.rolActual !== 'Paciente') {
        console.log('Recargando listas por evento en tiempo real...');
        this.cargarTriage();
        this.cargarPacientes();
      }
    });
  }

  cambiarRolSuperuser(nuevoRol: string) {
    if (this.rolActual === nuevoRol) return;
    this.rolActual = nuevoRol;
    this.pacienteParaDerivacion = null;
    localStorage.setItem('portalSeleccionado', nuevoRol);
    this.mostrarExito(`Cambiado a perspectiva: ${nuevoRol}`);

    if (nuevoRol === 'Enfermera') {
      this.vistaActual = 'triage';
      this.cargarTriage();
    } else if (nuevoRol === 'Farmacia') {
      this.vistaActual = 'farmacia';
    } else if (nuevoRol === 'Laboratorio') {
      this.vistaActual = 'laboratorio';
      this.cargarTriage();
      this.cargarPacientes();
    } else if (nuevoRol === 'Administrador') {
      this.vistaActual = 'listado';
      this.cargarUsuariosAdmin();
      this.cargarPacientes();
    } else if (nuevoRol === 'Paciente') {
      this.vistaActual = 'paciente';
    } else if (nuevoRol === 'Admisión') {
      if (this.vistaActual === 'farmacia' || this.vistaActual === 'auditoria' || this.vistaActual === 'paciente' || this.vistaActual === 'laboratorio' || this.vistaActual === 'saturacion') {
        this.vistaActual = 'listado';
      }
      this.cargarTriage();
      this.cargarPacientes();
    } else {
      this.cargarTriage();
      this.cargarPacientes();
      if (nuevoRol === 'Médico') {
        this.iniciarBoxMedico();
        if (this.vistaActual === 'registro') {
          this.vistaActual = 'listado';
        }
      }
    }
    this.cdr.detectChanges();
  }

  iniciarBoxMedico() {
    this.cargarBoxesClinicosDisponibles();
    const guardado = typeof localStorage !== 'undefined' ? localStorage.getItem('mi_box_urgencia') : null;
    if (guardado) {
      this.miBoxAsignado = guardado;
      const nombreGuardado = localStorage.getItem('nombre_usuario') || this.nombreUsuario;
      const nombreMedico = nombreGuardado
        ? (!nombreGuardado.toLowerCase().startsWith('dr') ? `Dr(a). ${nombreGuardado}` : nombreGuardado)
        : 'Dr. Facultativo de Turno';
      const rut = localStorage.getItem('rut_usuario') || '';
      this.streamingHospitalService.adscribirMedicoABox(this.miBoxAsignado, nombreMedico, rut, 'Medicina General', 'ASIGNAR').subscribe({
        next: () => {},
        error: (err) => {
          // Si el box previo ahora pertenece a otro colega, resetear
          this.miBoxAsignado = '';
          localStorage.removeItem('mi_box_urgencia');
          const msg = err?.error?.mensaje || 'El box asignado previamente ya no se encuentra disponible.';
          this.mostrarError(msg);
        }
      });
    }
  }

  estaBoxOcupadoPorOtroColega(box: any): boolean {
    if (!box || (!box.tieneMedicoAsignado && !box.medicoDeTurno)) return false;
    const miRut = (localStorage.getItem('rut_usuario') || '').trim();
    const miNombre = (localStorage.getItem('nombre_usuario') || this.nombreUsuario || '').trim().toLowerCase();

    // Si coincide con mi box asignado actual, no es de otro colega
    if (this.miBoxAsignado && box.boxId === this.miBoxAsignado) return false;

    // Si el RUT coincide conmigo, es mi propio turno
    if (miRut && box.rutMedicoDeTurno && miRut.toLowerCase() === box.rutMedicoDeTurno.toLowerCase()) {
      return false;
    }

    // Si el nombre coincide conmigo, es mi propio turno
    const medicoEnBox = (box.medicoDeTurno || '').toLowerCase();
    if (miNombre && (medicoEnBox.includes(miNombre) || miNombre.includes(medicoEnBox.replace('dr(a).', '').replace('dr.', '').trim()))) {
      return false;
    }

    // Está asignado a otro profesional
    return true;
  }

  cargarBoxesClinicosDisponibles() {
    this.streamingHospitalService.obtenerSnapshotSaturacion().subscribe({
      next: (snap) => {
        if (snap?.capacidadBoxes?.detalleBoxes) {
          this.boxesClinicosDisponibles = snap.capacidadBoxes.detalleBoxes.filter(
            (b: any) => b.tipo !== 'TRIAGE_ENFERMERIA'
          );
          this.cdr.detectChanges();
        }
      },
      error: () => {}
    });
  }

  alCambiarMiBoxTurno() {
    const boxPrevio = typeof localStorage !== 'undefined' ? localStorage.getItem('mi_box_urgencia') || '' : '';
    const nuevoBox = this.miBoxAsignado;

    const nombreGuardado = localStorage.getItem('nombre_usuario') || this.nombreUsuario;
    const nombreMedico = nombreGuardado
      ? (!nombreGuardado.toLowerCase().startsWith('dr') ? `Dr(a). ${nombreGuardado}` : nombreGuardado)
      : 'Dr. Facultativo de Turno';
    const rut = localStorage.getItem('rut_usuario') || '';

    if (!nuevoBox) {
      this.streamingHospitalService.adscribirMedicoABox('', nombreMedico, rut, 'Medicina General', 'LIBERAR').subscribe({
        next: () => {
          localStorage.removeItem('mi_box_urgencia');
          this.miBoxAsignado = '';
          this.mostrarExito('Has liberado tu box de guardia.');
          this.cargarTriage();
        },
        error: (err) => {
          this.miBoxAsignado = boxPrevio;
          this.mostrarError(err?.error?.mensaje || 'Error al liberar el box de guardia.');
        }
      });
      return;
    }

    this.streamingHospitalService.adscribirMedicoABox(nuevoBox, nombreMedico, rut, 'Medicina General', 'ASIGNAR').subscribe({
      next: () => {
        localStorage.setItem('mi_box_urgencia', nuevoBox);
        this.mostrarExito(`🩺 Box asignado para tu guardia: ${nuevoBox}`);
        this.cargarTriage();
      },
      error: (err) => {
        this.miBoxAsignado = boxPrevio;
        const msg = err?.error?.mensaje || 'Error al asignar el box de guardia. El box ya se encuentra ocupado por otro médico.';
        this.mostrarError(msg);
        this.cdr.detectChanges();
      }
    });
  }

  cargarMedicos() {
    this.pacienteService.obtenerMedicos().subscribe({
      next: (medicos) => {
        if (medicos && medicos.length > 0) {
          this.medicos = medicos.map(u => ({ ...u, estado: u.estado === true || u.estado === 1 || u.estado === '1' }));
        }
      },
      error: () => { }
    });
  }

  toggleMenuMovil() {
    this.menuMovilAbierto = !this.menuMovilAbierto;
  }

  cerrarMenuMovil() {
    this.menuMovilAbierto = false;
  }

  cambiarVista(vista: 'listado' | 'registro' | 'detalle' | 'triage' | 'reportes' | 'farmacia' | 'auditoria' | 'paciente' | 'laboratorio' | 'saturacion') {
    if (this.rolActual === 'Paciente') {
      this.vistaActual = 'paciente';
      return;
    }
    if (vista === 'triage' && this.rolActual === 'Administrador') {
      this.vistaActual = 'listado';
      return;
    }
    if ((vista === 'farmacia' || vista === 'auditoria') && this.rolActual === 'Admisión') {
      this.vistaActual = 'listado';
      return;
    }
    // Al navegar manualmente entre vistas, limpiar cualquier paciente derivado previo
    this.pacienteParaDerivacion = null;
    this.vistaActual = vista;
    this.cerrarMenuMovil();
    this.limpiarAlertas();
    if (vista === 'listado') {
      this.cargarPacientes();
      if (this.rolActual === 'Administrador') {
        this.cargarUsuariosAdmin();
      }
    }
    if (vista === 'triage' || vista === 'laboratorio') this.cargarTriage();
    if (vista === 'reportes') this.cargarReportes();
  }

  // ── Pacientes & CRUD ─────────────────────────────────────────
  cargarPacientes() {
    this.pacienteService.listarPacientes().subscribe({
      next: (data) => {
        this.pacientes = data.map(paciente => {
          const clinicos = paciente.datosClinicosSensibles || {};
          return {
            ...paciente,
            estado: paciente.estado === true || paciente.estado === 1 || paciente.estado === '1',
            grupoSanguineo: clinicos.grupoSanguineo || 'N/R',
            pesoKg: clinicos.pesoKg || null,
            alturaCm: clinicos.alturaCm || null,
            niegaAlergias: clinicos.niegaAlergias === true,
            alergias: Array.isArray(clinicos.alergias) ? clinicos.alergias : [],
            enfermedadesCronicas: Array.isArray(clinicos.enfermedadesCronicas) ? clinicos.enfermedadesCronicas : [],
            farmacosHabituales: Array.isArray(clinicos.farmacosHabituales) ? clinicos.farmacosHabituales : [],
            sintomasGuia: Array.isArray(clinicos.sintomasGuia) ? clinicos.sintomasGuia : [],
            relatoAnamnesis: clinicos.relatoAnamnesis || ''
          };
        });
        this.cdr.detectChanges();
      },
      error: () => {
        this.mostrarError('Error al conectar con el servidor para cargar pacientes.');
        this.cdr.detectChanges();
      }
    });
  }

  // ── Usuarios Institucionales (Exclusivo Administrador) ───────────
  cargarUsuariosAdmin() {
    this.pacienteService.listarUsuariosAdmin().subscribe({
      next: (usuarios) => {
        this.medicos = usuarios
          .filter(u => u.roles && u.roles.some((r: string) => r.includes('MEDICO')))
          .map(u => ({ ...u, estado: u.estado === true || u.estado === 1 || u.estado === '1' }));
        this.personalAdmision = usuarios
          .filter(u => u.roles && u.roles.some((r: string) => r.includes('ADMISION')))
          .map(u => ({ ...u, estado: u.estado === true || u.estado === 1 || u.estado === '1' }));
        this.enfermeras = usuarios
          .filter(u => u.roles && u.roles.some((r: string) => r.includes('ENFERMERA')))
          .map(u => ({ ...u, estado: u.estado === true || u.estado === 1 || u.estado === '1' }));
        this.farmaceuticos = usuarios
          .filter(u => u.roles && u.roles.some((r: string) => r.includes('FARMACEUTICO') || r.includes('FARMACIA')))
          .map(u => ({ ...u, estado: u.estado === true || u.estado === 1 || u.estado === '1' }));
        this.cdr.detectChanges();
      },
      error: () => {
        // En caso de que no sea admin o falle la conexión
        this.cdr.detectChanges();
      }
    });
  }

  toggleEstadoUsuarioAdmin(usuario: any) {
    const nuevoEstado = !usuario.estado;
    const accion = nuevoEstado
      ? this.pacienteService.activarUsuarioAdmin(usuario.idUsuario)
      : this.pacienteService.desactivarUsuarioAdmin(usuario.idUsuario);

    usuario.estado = nuevoEstado;

    accion.subscribe({
      next: (resp: any) => {
        this.mostrarExito(resp?.mensaje || `Usuario ${nuevoEstado ? 'habilitado' : 'bloqueado'} exitosamente.`);
        this.cargarUsuariosAdmin();
      },
      error: (err: any) => {
        usuario.estado = !nuevoEstado;
        this.mostrarError(err.error?.mensaje || 'Error al cambiar estado del usuario.');
      }
    });
  }

  guardarEdicionUsuarioAdmin(evento: { idUsuario: number, payload: any }) {
    this.pacienteService.actualizarUsuarioAdmin(evento.idUsuario, evento.payload).subscribe({
      next: (resp: any) => {
        this.mostrarExito(`Cuenta de ${resp?.nombre || 'usuario'} actualizada exitosamente.`);
        this.cargarUsuariosAdmin();
        this.cargarMedicos();
      },
      error: (err: any) => {
        this.mostrarError(err.error?.mensaje || err.error?.error || 'Error al actualizar cuenta institucional.');
      }
    });
  }

  solicitarDerivacionTriage(paciente: any) {
    if (this.rolActual === 'Administrador') {
      this.mostrarError('El rol Administrador no tiene atribuciones clínicas ni de derivación a Triage.');
      return;
    }
    this.pacienteParaDerivacion = paciente ? { ...paciente } : null;
    this.vistaActual = 'triage';
  }

  get cantidadTriageVisibles(): number {
    if (this.rolActual !== 'Médico') {
      return this.listaTriage.length;
    }
    const nombreMedico = (this.nombreUsuario || localStorage.getItem('nombre_usuario') || '').trim().toLowerCase();
    return this.listaTriage.filter(item => {
      const medicoAsignado = (item.medicoTratante || '').trim();
      const esPoolGeneral = !medicoAsignado ||
        medicoAsignado.toLowerCase().includes('turno') ||
        medicoAsignado.toLowerCase().includes('sin asignar') ||
        medicoAsignado.toLowerCase().includes('sin preferencia');
      if (esPoolGeneral) return true;
      const asignadoLower = medicoAsignado.toLowerCase();
      return asignadoLower.includes(nombreMedico) || nombreMedico.includes(asignadoLower);
    }).length;
  }

  // ── Topbar & Buscador Global RBAC ─────────────────────────────
  obtenerIniciales(): string {
    if (!this.nombreUsuario || this.nombreUsuario.trim() === '') {
      return this.rolActual === 'Administrador' ? 'AD' : (this.rolActual === 'Admisión' ? 'RC' : 'MD');
    }
    const partes = this.nombreUsuario.trim().split(/\s+/);
    if (partes.length === 1) {
      return partes[0].substring(0, 2).toUpperCase();
    }
    return (partes[0][0] + partes[partes.length - 1][0]).toUpperCase();
  }

  obtenerNombreMostrar(): string {
    if (this.nombreUsuario && this.nombreUsuario.trim() !== '') {
      return this.nombreUsuario;
    }
    return this.rolActual === 'Administrador' ? 'Administrador General' : (this.rolActual === 'Admisión' ? 'Personal de Admisión' : 'Médico de Turno');
  }

  obtenerResultadosBusquedaGlobal(): { pacientes: any[], medicos: any[], personalAdmision: any[], farmaceuticos: any[] } {
    const q = (this.busquedaGlobal || '').trim().toLowerCase();
    if (!q) {
      return { pacientes: [], medicos: [], personalAdmision: [], farmaceuticos: [] };
    }

    const pacientesCoincidentes = this.pacientes.filter(p =>
      (p.nombre && p.nombre.toLowerCase().includes(q)) ||
      (p.rut && p.rut.toLowerCase().includes(q)) ||
      (p.email && p.email.toLowerCase().includes(q))
    ).slice(0, 5);

    if (this.rolActual !== 'Administrador') {
      return {
        pacientes: pacientesCoincidentes,
        medicos: [],
        personalAdmision: [],
        farmaceuticos: []
      };
    }

    // Si es Administrador, busca multientidad en Médicos, Admisión y Farmacia
    const medicosCoincidentes = this.medicos.filter(m =>
      (m.nombre && m.nombre.toLowerCase().includes(q)) ||
      (m.rut && m.rut.toLowerCase().includes(q)) ||
      (m.email && m.email.toLowerCase().includes(q)) ||
      (m.especialidad && m.especialidad.toLowerCase().includes(q))
    ).slice(0, 4);

    const admisionCoincidentes = this.personalAdmision.filter(a =>
      (a.nombre && a.nombre.toLowerCase().includes(q)) ||
      (a.rut && a.rut.toLowerCase().includes(q)) ||
      (a.email && a.email.toLowerCase().includes(q))
    ).slice(0, 4);

    const farmaciaCoincidentes = this.farmaceuticos.filter(f =>
      (f.nombre && f.nombre.toLowerCase().includes(q)) ||
      (f.rut && f.rut.toLowerCase().includes(q)) ||
      (f.email && f.email.toLowerCase().includes(q)) ||
      (f.especialidad && f.especialidad.toLowerCase().includes(q))
    ).slice(0, 4);

    return {
      pacientes: pacientesCoincidentes,
      medicos: medicosCoincidentes,
      personalAdmision: admisionCoincidentes,
      farmaceuticos: farmaciaCoincidentes
    };
  }

  tieneResultadosBusqueda(): boolean {
    const res = this.obtenerResultadosBusquedaGlobal();
    return res.pacientes.length > 0 || res.medicos.length > 0 || res.personalAdmision.length > 0 || res.farmaceuticos.length > 0;
  }

  seleccionarPacienteBusqueda(paciente: any) {
    this.busquedaGlobal = '';
    this.busquedaGlobalAbierta = false;
    this.verDetallePaciente(paciente);
  }

  seleccionarUsuarioBusqueda(usuario: any) {
    this.busquedaGlobal = '';
    this.busquedaGlobalAbierta = false;
    this.vistaActual = 'listado';
  }

  limpiarBusquedaGlobal() {
    this.busquedaGlobal = '';
    this.busquedaGlobalAbierta = false;
  }

  onFocusBusqueda() {
    this.busquedaGlobalAbierta = true;
  }

  onBlurBusqueda() {
    setTimeout(() => {
      this.busquedaGlobalAbierta = false;
    }, 250);
  }

  verDetallePaciente(paciente: any) {
    this.vistaOrigen = 'listado';
    this.pacienteSeleccionado = { ...paciente };
    this.vistaActual = 'detalle';
  }

  verFichaDesdeTriage(item: any) {
    this.vistaOrigen = 'triage';
    const rut = (item.rutPaciente || item.rut || '').trim();
    const pacienteEncontrado = this.pacientes.find(p => p.rut === rut);
    if (pacienteEncontrado) {
      this.pacienteSeleccionado = { ...pacienteEncontrado };
      this.vistaActual = 'detalle';
    } else {
      this.pacienteService.buscarPorRut(rut).subscribe({
        next: (p: any) => {
          const clinicos = p.datosClinicosSensibles || {};
          this.pacienteSeleccionado = {
            ...p,
            estado: p.estado === true || p.estado === 1 || p.estado === '1',
            grupoSanguineo: clinicos.grupoSanguineo || 'N/R',
            pesoKg: clinicos.pesoKg || null,
            alturaCm: clinicos.alturaCm || null,
            niegaAlergias: clinicos.niegaAlergias === true,
            alergias: Array.isArray(clinicos.alergias) ? clinicos.alergias : [],
            enfermedadesCronicas: Array.isArray(clinicos.enfermedadesCronicas) ? clinicos.enfermedadesCronicas : [],
            farmacosHabituales: Array.isArray(clinicos.farmacosHabituales) ? clinicos.farmacosHabituales : [],
            sintomasGuia: Array.isArray(clinicos.sintomasGuia) ? clinicos.sintomasGuia : [],
            relatoAnamnesis: clinicos.relatoAnamnesis || ''
          };
          this.vistaActual = 'detalle';
          this.cdr.detectChanges();
        },
        error: () => {
          this.mostrarError('No se pudo cargar la ficha clínica del paciente.');
        }
      });
    }
  }

  volverDesdeDetalle() {
    this.cambiarVista(this.vistaOrigen || 'listado');
  }

  guardarEdicionPaciente(pacienteEditado: any) {
    const payload: any = {
      email: pacienteEditado.email,
      prevision: pacienteEditado.prevision,
      sexoBiologico: pacienteEditado.sexoBiologico,
      datosClinicosSensibles: {
        grupoSanguineo: (pacienteEditado.grupoSanguineo && pacienteEditado.grupoSanguineo !== 'N/R') ? pacienteEditado.grupoSanguineo : null,
        pesoKg: pacienteEditado.pesoKg,
        alturaCm: pacienteEditado.alturaCm,
        niegaAlergias: pacienteEditado.niegaAlergias || false,
        alergias: pacienteEditado.alergias || [],
        enfermedadesCronicas: pacienteEditado.enfermedadesCronicas || [],
        farmacosHabituales: pacienteEditado.farmacosHabituales || [],
        sintomasGuia: pacienteEditado.sintomasGuia || [],
        relatoAnamnesis: pacienteEditado.relatoAnamnesis || ''
      }
    };

    this.pacienteService.actualizarDatosClinicos(pacienteEditado.rut, payload).subscribe({
      next: (resp: any) => {
        this.mostrarExito('Ficha médica actualizada exitosamente con estándares CIE-10 y vademécum.');
        this.cargarPacientes();
        if (this.rolActual !== 'Administrador') {
          this.cargarTriage();
        }
      },
      error: (err: any) => {
        this.mostrarError(err.error?.mensaje || err.error?.error || 'Error al actualizar la ficha clínica.');
      }
    });
  }

  solicitarCambioEstado(paciente: any) {
    this.pacienteCambioEstado = paciente;
    this.modalCambioEstadoAbierto = true;
  }

  cancelarCambioEstado() {
    this.modalCambioEstadoAbierto = false;
    this.pacienteCambioEstado = null;
  }

  confirmarCambioEstado() {
    const paciente = this.pacienteCambioEstado;
    this.cancelarCambioEstado();
    if (paciente) {
      this.toggleEstadoPaciente(paciente);
    }
  }

  toggleEstadoPaciente(paciente: any) {
    const nuevoEstado = !paciente.estado;
    const accion = nuevoEstado ? this.pacienteService.activarPaciente(paciente.rut) : this.pacienteService.desactivarPaciente(paciente.rut);
    this.actualizarEstadoEnLista(paciente.rut, nuevoEstado);

    accion.subscribe({
      next: () => {
        this.mostrarExito(`Paciente ${nuevoEstado ? 'activado' : 'desactivado'} correctamente.`);
      },
      error: (err) => {
        this.actualizarEstadoEnLista(paciente.rut, !nuevoEstado);
        this.mostrarError(err.error?.mensaje || 'Error al cambiar estado del paciente.');
      }
    });
  }

  private actualizarEstadoEnLista(rut: string, estado: boolean) {
    this.pacientes = this.pacientes.map(paciente =>
      paciente.rut === rut ? { ...paciente, estado } : paciente
    );
  }

  async registrarNuevoPaciente(data: any) {
    if (this.registroEnProceso) return;
    this.registroEnProceso = true;
    this.limpiarAlertas();
    console.log('[REGISTRO] Iniciando registro sincronizado (Firebase Auth + MySQL), data:', data);

    const email = data.email ? data.email.trim().toLowerCase() : '';
    const contrasena = data.contrasena ? data.contrasena.trim() : (data.tipo === 'PACIENTE' ? 'Paciente1234!' : '');

    if (!contrasena || contrasena.length < 6) {
      this.registroEnProceso = false;
      this.mostrarError('La contraseña debe tener al menos 6 caracteres.');
      this.cdr.markForCheck();
      return;
    }

    // 1. Crear o sincronizar usuario en Firebase Authentication
    try {
      await this.firebaseUserService.crearUsuarioFirebase(email, contrasena);
      console.log('[REGISTRO] Usuario habilitado en Firebase Authentication:', email);
    } catch (fbErr: any) {
      this.registroEnProceso = false;
      console.error('[REGISTRO] Error en Firebase Auth:', fbErr);
      this.mostrarError(`Error en Firebase Authentication: ${fbErr.message || 'No se pudo crear la credencial'}`);
      this.cdr.markForCheck();
      return;
    }

    // 2. Persistir en la base de datos MySQL a través del Backend
    if (data.tipo === 'MEDICO' || data.tipo === 'ADMISION' || data.tipo === 'ENFERMERA' || data.tipo === 'FARMACEUTICO') {
      const payload = {
        rut: data.rut,
        nombre: data.nombre,
        email: email,
        contrasena: contrasena,
        especialidad: data.especialidad || (data.tipo === 'MEDICO' ? 'Medicina General' : (data.tipo === 'ENFERMERA' ? 'Triage y Cuidados' : (data.tipo === 'FARMACEUTICO' ? 'Farmacia Hospitalaria & Bodega' : null)))
      };
      console.log('[REGISTRO] Llamando registrarPersonalAdmin, url:', 'api/auth/admin/registro?rol=' + data.rol);

      this.pacienteService.registrarPersonalAdmin(payload, data.rol).pipe(timeout(10000), finalize(() => {
        this.registroEnProceso = false;
        this.cdr.markForCheck();
      })).subscribe({
        next: (resp) => {
          console.log('[REGISTRO] SUCCESS:', resp);
          let cargo = 'Personal de Admisión';
          if (data.tipo === 'MEDICO') cargo = 'Médico';
          else if (data.tipo === 'ENFERMERA') cargo = 'Enfermero/a';
          else if (data.tipo === 'FARMACEUTICO') cargo = 'Químico Farmacéutico';

          this.mostrarExito(`¡${cargo} (${data.nombre}) creado exitosamente y habilitado en Firebase Authentication!`);
          this.cargarUsuariosAdmin();
          this.cargarMedicos();
          this.vistaActual = 'listado';
          this.cdr.markForCheck();
        },
        error: (err) => {
          console.error('[REGISTRO] ERROR Backend:', err);
          this.mostrarError(err.error?.mensaje || err.error?.error || 'No se pudo registrar el funcionario en la base de datos.');
          this.cdr.markForCheck();
        }
      });
      return;
    }

    // Registro de Paciente Clínico (desde Administrador o Admisión)
    const payload = {
      email: email,
      contrasena: contrasena,
      nombre: data.nombre,
      rol: 'ROLE_PACIENTE',
      rut: data.rut,
      prevision: data.prevision,
      sexoBiologico: data.sexoBiologico || 'OTRO',
      grupoSanguineo: data.grupoSanguineo || 'N/R',
      pesoKg: data.pesoKg || null,
      alturaCm: data.alturaCm || null,
      alergias: data.alergias || [],
      enfermedadesCronicas: data.enfermedadesCronicas || []
    };
    console.log('[REGISTRO] Llamando registrarPaciente, url:', 'api/auth/registro');

    this.pacienteService.registrarPaciente(payload).pipe(timeout(10000), finalize(() => {
      this.registroEnProceso = false;
      this.cdr.markForCheck();
    })).subscribe({
      next: (resp) => {
        console.log('[REGISTRO] SUCCESS Paciente:', resp);
        this.mostrarExito('¡Paciente registrado con éxito y habilitado en Firebase Authentication!');
        this.cargarPacientes();
        this.vistaActual = 'listado';
        this.cdr.markForCheck();
      },
      error: (err) => {
        console.error('[REGISTRO] ERROR Backend:', err);
        this.mostrarError(err.error?.mensaje || err.error?.error || 'No se pudo registrar la ficha del paciente en la base de datos.');
        this.cdr.markForCheck();
      }
    });
  }

  // ── Triage & Lista de Espera ────────────────────────────────
  cargarTriage() {
    // Elegir el endpoint adecuado segun el rol
    let obs;
    if (this.rolActual === 'Enfermera') {
      obs = this.triageService.obtenerPendientesEnfermera();
    } else if (this.rolActual === 'Médico') {
      obs = this.triageService.obtenerListaEsperaMedico();
    } else {
      obs = this.triageService.obtenerActivos();
    }
    obs.subscribe({
      next: (data) => {
        this.listaTriage = data;
        this.cdr.detectChanges();
      },
      error: () => {
        this.mostrarError('Error al cargar la lista de espera de triage.');
        this.cdr.detectChanges();
      }
    });
  }

  ingresarTriage(datosIngreso: any) {
    this.triageService.ingresarTriage(datosIngreso).subscribe({
      next: () => {
        this.mostrarExito('Paciente ingresado a Lista de Espera.');
        this.cargarTriage();
        this.vistaActual = 'triage';
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al ingresar paciente a Triage.');
      }
    });
  }

  // La enfermera clasifica la urgencia y deriva el paciente al médico
  clasificarTriage(evento: { idListaEspera: number; nivelUrgencia: string; medicoTratante?: string; observaciones?: string }) {
    this.triageService.clasificarTriage(evento.idListaEspera, {
      nivelUrgencia: evento.nivelUrgencia,
      medicoTratante: evento.medicoTratante,
      observaciones: evento.observaciones
    }).subscribe({
      next: () => {
        this.mostrarExito('Paciente clasificado y derivado al médico exitosamente.');
        this.cargarTriage();
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al clasificar paciente.');
      }
    });
  }

  iniciarAtencion(item: any) {
    const nombreGuardado = localStorage.getItem('nombre_usuario') || this.nombreUsuario;
    const nombreMedico = nombreGuardado
      ? (this.rolActual === 'Médico' && !nombreGuardado.toLowerCase().startsWith('dr') ? `Dr(a). ${nombreGuardado}` : nombreGuardado)
      : (this.rolActual === 'Médico' ? 'Dr. Facultativo de Turno' : 'Personal Clínico');

    const boxTag = this.miBoxAsignado ? `[BOX_ID:${this.miBoxAsignado}]` : '';

    this.triageService.iniciarAtencion(item.idListaEspera, { 
      medicoTratante: nombreMedico,
      observaciones: boxTag
    }).subscribe({
      next: () => {
        this.mostrarExito(`Atención médica iniciada para ${item.nombrePaciente} por ${nombreMedico}.`);
        this.cargarTriage();
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al iniciar atención.');
      }
    });
  }

  darAltaMedica(evento: { item: any, diagnostico: string, observaciones?: string, indicaciones?: string, farmacos?: any[] }) {
    const nombreGuardado = localStorage.getItem('nombre_usuario') || this.nombreUsuario;
    const nombreMedico = nombreGuardado
      ? (this.rolActual === 'Médico' && !nombreGuardado.toLowerCase().startsWith('dr') ? `Dr(a). ${nombreGuardado}` : nombreGuardado)
      : (evento.item.medicoTratante || (this.rolActual === 'Médico' ? 'Dr. Facultativo de Turno' : 'Personal Clínico'));

    this.triageService.darAlta(evento.item.idListaEspera, {
      diagnostico: evento.diagnostico,
      observaciones: evento.observaciones,
      indicaciones: evento.indicaciones,
      farmacos: evento.farmacos,
      medicoTratante: nombreMedico
    }).subscribe({
      next: () => {
        this.mostrarExito(`Alta médica registrada con éxito para ${evento.item.nombrePaciente}.`);
        this.cargarTriage();
        this.cargarReportes();
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al registrar alta médica.');
      }
    });
  }

  reasignarAtencionMedica(item: any) {
    const nombreGuardado = localStorage.getItem('nombre_usuario') || this.nombreUsuario;
    const nombreMedico = nombreGuardado
      ? (this.rolActual === 'Médico' && !nombreGuardado.toLowerCase().startsWith('dr') ? `Dr(a). ${nombreGuardado}` : nombreGuardado)
      : (this.rolActual === 'Médico' ? 'Dr. Facultativo de Turno' : 'Personal Clínico');

    const medicoAnterior = item.medicoTratante || 'Médico Asignado';
    if (!confirm(`¿Confirmas que deseas asumir la atención médica de ${item.nombrePaciente} (actualmente en atención con ${medicoAnterior})?`)) {
      return;
    }

    this.triageService.reasignarAtencion(item.idListaEspera, {
      medicoTratante: nombreMedico,
      observaciones: `Traspaso de caso asumido por ${nombreMedico}`
    }).subscribe({
      next: () => {
        this.mostrarExito(`Caso de ${item.nombrePaciente} reasignado exitosamente a ${nombreMedico}.`);
        this.cargarTriage();
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al reasignar atención médica.');
      }
    });
  }

  // ── Reportes ────────────────────────────────────────────────
  cargarReportes() {
    this.triageService.obtenerReportes().subscribe({
      next: (data) => {
        this.reportesData = data;
        this.cdr.detectChanges();
      },
      error: () => {
        this.mostrarError('Error al cargar reportes y métricas.');
        this.cdr.detectChanges();
      }
    });

    this.triageService.obtenerTodos().subscribe({
      next: (data) => {
        this.historialTriage = data;
        this.cdr.detectChanges();
      }
    });
  }

  // ── Gestión de Cuenta y Cambio de Contraseña ──────────────
  abrirGestionCuenta() {
    this.modalGestionCuentaAbierto = true;
    this.errorCambioPass = '';
    this.formPassword = { actual: '', nueva: '', confirmacion: '' };
  }

  cerrarGestionCuenta() {
    this.modalGestionCuentaAbierto = false;
    this.errorCambioPass = '';
    this.formPassword = { actual: '', nueva: '', confirmacion: '' };
  }

  ejecutarCambioPassword() {
    this.errorCambioPass = '';

    if (!this.formPassword.actual) {
      this.errorCambioPass = 'Por favor ingresa tu contraseña actual (temporal).';
      return;
    }

    if (!this.formPassword.nueva || this.formPassword.nueva.length < 6) {
      this.errorCambioPass = 'La nueva contraseña debe tener al menos 6 caracteres.';
      return;
    }

    if (this.formPassword.nueva !== this.formPassword.confirmacion) {
      this.errorCambioPass = 'La nueva contraseña y su confirmación no coinciden.';
      return;
    }

    this.guardandoPass = true;
    const payload = {
      contrasenaActual: this.formPassword.actual,
      nuevaContrasena: this.formPassword.nueva
    };

    this.pacienteService.cambiarPassword(payload).subscribe({
      next: (resp) => {
        this.guardandoPass = false;
        this.cerrarGestionCuenta();
        this.mostrarExito('¡Contraseña actualizada exitosamente! Usa tu nueva clave en tu próximo inicio de sesión.');
      },
      error: (err) => {
        this.guardandoPass = false;
        this.errorCambioPass = err.error?.mensaje || err.error?.error || 'Error al cambiar la contraseña. Verifica que la contraseña actual sea correcta.';
      }
    });
  }

  // ── Utilidades ──────────────────────────────────────────────
  mostrarExito(msg: string) {
    this.mensajeExito = msg;
    this.mensajeError = '';
    setTimeout(() => this.mensajeExito = '', 5000);
  }

  mostrarError(msg: string) {
    this.mensajeError = msg;
    this.mensajeExito = '';
    setTimeout(() => this.mensajeError = '', 6000);
  }

  limpiarAlertas() {
    this.mensajeExito = '';
    this.mensajeError = '';
  }

  cerrarSesion() {
    const boxAsignado = this.miBoxAsignado || (typeof localStorage !== 'undefined' ? localStorage.getItem('mi_box_urgencia') : null);
    const rut = typeof localStorage !== 'undefined' ? localStorage.getItem('rut_usuario') || '' : '';
    const nombre = this.nombreUsuario || (typeof localStorage !== 'undefined' ? localStorage.getItem('nombre_usuario') || '' : '');

    let logoutEjecutado = false;
    const finalizarLogout = () => {
      if (logoutEjecutado) return;
      logoutEjecutado = true;
      localStorage.removeItem('token_clinica');
      localStorage.removeItem('portalSeleccionado');
      localStorage.removeItem('nombre_usuario');
      localStorage.removeItem('rut_usuario');
      localStorage.removeItem('user_roles');
      localStorage.removeItem('user_email');
      localStorage.removeItem('mi_box_urgencia');
      this.miBoxAsignado = '';
      this.router.navigate(['/']);
    };

    if (boxAsignado && this.rolActual === 'Médico') {
      this.streamingHospitalService.adscribirMedicoABox(boxAsignado, nombre, rut, 'Medicina General', 'LIBERAR').subscribe({
        next: () => finalizarLogout(),
        error: () => finalizarLogout()
      });
      // Fallback de seguridad en caso de demora de red
      setTimeout(() => finalizarLogout(), 1200);
    } else {
      finalizarLogout();
    }
  }
}
