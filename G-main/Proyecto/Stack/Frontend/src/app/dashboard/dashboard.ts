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

@Component({
  selector: 'app-dashboard',
  imports: [
    CommonModule,
    FormsModule,
    PacienteListaComponent,
    PacienteDetalleComponent,
    PacienteRegistroComponent,
    TriageTableroComponent,
    ReportesClinicosComponent
  ],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss'
})
export class Dashboard implements OnInit {
  rolActual: string = 'Administrador';
  vistaActual: 'listado' | 'registro' | 'detalle' | 'triage' | 'reportes' = 'listado';

  pacientes: any[] = [];
  medicos: any[] = [];
  personalAdmision: any[] = [];
  personalEnfermeria: any[] = [];
  pacienteSeleccionado: any = null;
  pacienteParaDerivacion: any = null;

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
    this.cargarPacientes();
    // Cargar triage para Admision, Enfermera y Medico
    if (this.rolActual !== 'Administrador') {
      this.cargarTriage();
    }
    this.cargarReportes();
    this.cargarMedicos();
    if (this.rolActual === 'Administrador') {
      this.cargarUsuariosAdmin();
    }
    // La enfermera siempre entra en vista triage
    if (this.rolActual === 'Enfermera') {
      this.vistaActual = 'triage';
    }

    // Suscripción a Firebase RTDB para recarga automática
    this.realtimeSyncService.triageUpdates$.subscribe(() => {
      console.log('Recargando listas por evento en tiempo real...');
      this.cargarTriage();
      this.cargarPacientes();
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

  cambiarVista(vista: 'listado' | 'registro' | 'detalle' | 'triage' | 'reportes') {
    if (vista === 'triage' && this.rolActual === 'Administrador') {
      this.vistaActual = 'listado';
      return;
    }
    this.vistaActual = vista;
    this.cerrarMenuMovil();
    this.limpiarAlertas();
    if (vista === 'listado') {
      this.cargarPacientes();
      if (this.rolActual === 'Administrador') {
        this.cargarUsuariosAdmin();
      }
    }
    if (vista === 'triage' && this.rolActual !== 'Administrador') this.cargarTriage();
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
        this.personalEnfermeria = usuarios
          .filter(u => u.roles && u.roles.some((r: string) => r.includes('ENFERMERA') || r.includes('ENFERMERO')))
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

  obtenerResultadosBusquedaGlobal(): { pacientes: any[], medicos: any[], personalAdmision: any[], personalEnfermeria: any[] } {
    const q = (this.busquedaGlobal || '').trim().toLowerCase();
    if (!q) {
      return { pacientes: [], medicos: [], personalAdmision: [], personalEnfermeria: [] };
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
        personalEnfermeria: []
      };
    }

    // Si es Administrador, busca multientidad en Médicos, Admisión y Enfermería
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

    const enfermeriaCoincidentes = this.personalEnfermeria.filter(e =>
      (e.nombre && e.nombre.toLowerCase().includes(q)) ||
      (e.rut && e.rut.toLowerCase().includes(q)) ||
      (e.email && e.email.toLowerCase().includes(q))
    ).slice(0, 4);

    return {
      pacientes: pacientesCoincidentes,
      medicos: medicosCoincidentes,
      personalAdmision: admisionCoincidentes,
      personalEnfermeria: enfermeriaCoincidentes
    };
  }

  tieneResultadosBusqueda(): boolean {
    const res = this.obtenerResultadosBusquedaGlobal();
    return res.pacientes.length > 0 || res.medicos.length > 0 || res.personalAdmision.length > 0 || res.personalEnfermeria.length > 0;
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
    this.pacienteSeleccionado = { ...paciente };
    this.vistaActual = 'detalle';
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
      next: (resp) => {
        this.mostrarExito('Ficha médica actualizada exitosamente con estándares CIE-10 y vademécum.');
        this.cargarPacientes();
      },
      error: (err) => {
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
    if (data.tipo === 'MEDICO' || data.tipo === 'ADMISION' || data.tipo === 'ENFERMERA') {
      const payload = {
        rut: data.rut,
        nombre: data.nombre,
        email: email,
        contrasena: contrasena,
        especialidad: data.especialidad || (data.tipo === 'MEDICO' ? 'Medicina General' : (data.tipo === 'ENFERMERA' ? 'Enfermería / Triage' : null))
      };
      console.log('[REGISTRO] Llamando registrarPersonalAdmin, url:', 'api/auth/admin/registro?rol=' + data.rol);

      this.pacienteService.registrarPersonalAdmin(payload, data.rol).pipe(timeout(10000), finalize(() => {
        this.registroEnProceso = false;
        this.cdr.markForCheck();
      })).subscribe({
        next: (resp) => {
          console.log('[REGISTRO] SUCCESS:', resp);
          const cargo = data.tipo === 'MEDICO' ? 'Médico' : (data.tipo === 'ENFERMERA' ? 'Enfermera/o' : 'Personal de Admisión');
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
      next: (resp: any) => {
        console.log('[REGISTRO] SUCCESS Paciente:', resp);
        // Ingresar automáticamente a la Lista de Espera de Triage
        const idPaciente = resp?.idUsuario || resp?.id || null;
        const datosIngreso: any = {
          rutPaciente: data.rut,
          nombrePaciente: data.nombre,
          nivelUrgencia: 'MEDIA',
          motivoConsulta: 'Ingreso desde Admisión',
          observaciones: ''
        };
        if (idPaciente) datosIngreso.idPaciente = idPaciente;

        this.triageService.ingresarTriage(datosIngreso).subscribe({
          next: () => {
            console.log('[REGISTRO] Paciente ingresado automáticamente a Triage.');
            this.cargarTriage();
          },
          error: (err: any) => {
            console.warn('[REGISTRO] No se pudo ingresar automáticamente al Triage:', err);
          }
        });

        this.mostrarExito('¡Paciente registrado y agregado automáticamente a la Lista de Espera!');
        this.cargarPacientes();
        this.vistaActual = 'triage';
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
  clasificarTriage(evento: { idListaEspera: number; nivelUrgencia: string; medicoTratante?: string; observaciones?: string; especialidad?: string }) {
    this.triageService.clasificarTriage(evento.idListaEspera, {
      nivelUrgencia: evento.nivelUrgencia,
      medicoTratante: evento.medicoTratante,
      observaciones: evento.observaciones,
      especialidad: evento.especialidad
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

    this.triageService.iniciarAtencion(item.idListaEspera, { medicoTratante: nombreMedico }).subscribe({
      next: () => {
        this.mostrarExito(`Atención médica iniciada para ${item.nombrePaciente} por ${nombreMedico}.`);
        this.cargarTriage();
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al iniciar atención.');
      }
    });
  }

  darAltaMedica(evento: { item: any, diagnostico: string, observaciones?: string }) {
    const nombreGuardado = localStorage.getItem('nombre_usuario') || this.nombreUsuario;
    const nombreMedico = evento.item.medicoTratante || (nombreGuardado
      ? (this.rolActual === 'Médico' && !nombreGuardado.toLowerCase().startsWith('dr') ? `Dr(a). ${nombreGuardado}` : nombreGuardado)
      : (this.rolActual === 'Médico' ? 'Dr. Facultativo de Turno' : 'Personal Clínico'));

    this.triageService.darAlta(evento.item.idListaEspera, {
      diagnostico: evento.diagnostico,
      observaciones: evento.observaciones,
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
    localStorage.removeItem('token_clinica');
    localStorage.removeItem('portalSeleccionado');
    localStorage.removeItem('nombre_usuario');
    this.router.navigate(['/']);
  }
}
