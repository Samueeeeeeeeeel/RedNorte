import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';

// Core Services
import { PacienteService } from '../core/services/paciente.service';
import { TriageService } from '../core/services/triage.service';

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
  pacienteSeleccionado: any = null;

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

  mensajeExito: string = '';
  mensajeError: string = '';
  menuMovilAbierto: boolean = false;

  constructor(
    private pacienteService: PacienteService,
    private triageService: TriageService,
    private router: Router
  ) {}

  ngOnInit(): void {
    const rolGuardado = localStorage.getItem('portalSeleccionado');
    if (rolGuardado) {
      this.rolActual = rolGuardado;
    }
    this.cargarPacientes();
    this.cargarTriage();
    this.cargarReportes();
  }

  toggleMenuMovil() {
    this.menuMovilAbierto = !this.menuMovilAbierto;
  }

  cerrarMenuMovil() {
    this.menuMovilAbierto = false;
  }

  cambiarVista(vista: 'listado' | 'registro' | 'detalle' | 'triage' | 'reportes') {
    this.vistaActual = vista;
    this.cerrarMenuMovil();
    this.limpiarAlertas();
    if (vista === 'listado') this.cargarPacientes();
    if (vista === 'triage') this.cargarTriage();
    if (vista === 'reportes') this.cargarReportes();
  }

  // ── Pacientes & CRUD ─────────────────────────────────────────
  cargarPacientes() {
    this.pacienteService.listarPacientes().subscribe({
      next: (data) => {
        this.pacientes = data;
      },
      error: () => {
        this.mostrarError('Error al conectar con el servidor para cargar pacientes.');
      }
    });
  }

  verDetallePaciente(paciente: any) {
    this.pacienteSeleccionado = { ...paciente };
    this.vistaActual = 'detalle';
  }

  guardarEdicionPaciente(pacienteEditado: any) {
    const payload: any = {
      email: pacienteEditado.email,
      prevision: pacienteEditado.prevision,
      datosClinicosSensibles: {
        grupoSanguineo: (pacienteEditado.grupoSanguineo && pacienteEditado.grupoSanguineo !== 'N/R') ? pacienteEditado.grupoSanguineo : null,
        pesoKg: pacienteEditado.pesoKg,
        alturaCm: pacienteEditado.alturaCm,
        alergias: pacienteEditado.alergias || [],
        enfermedadesCronicas: pacienteEditado.enfermedadesCronicas || []
      }
    };

    this.pacienteService.actualizarDatosClinicos(pacienteEditado.rut, payload).subscribe({
      next: (resp) => {
        this.mostrarExito('Ficha actualizada exitosamente.');
        this.cargarPacientes();
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || err.error?.error || 'Error al actualizar la ficha clínica.');
      }
    });
  }

  toggleEstadoPaciente(paciente: any) {
    const nuevoEstado = !paciente.estado;
    const accion = nuevoEstado ? this.pacienteService.activarPaciente(paciente.rut) : this.pacienteService.desactivarPaciente(paciente.rut);

    accion.subscribe({
      next: () => {
        paciente.estado = nuevoEstado;
        this.mostrarExito(`Paciente ${nuevoEstado ? 'activado' : 'desactivado'} correctamente.`);
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al cambiar estado del paciente.');
      }
    });
  }

  registrarNuevoPaciente(data: any) {
    if (data.tipo === 'MEDICO' || data.tipo === 'ADMISION') {
      const payload = {
        rut: data.rut,
        nombre: data.nombre,
        email: data.email,
        contrasena: data.contrasena
      };

      this.pacienteService.registrarPersonalAdmin(payload, data.rol).subscribe({
        next: () => {
          const cargo = data.tipo === 'MEDICO' ? 'Médico Institucional' : 'Personal de Admisión';
          this.mostrarExito(`¡${cargo} (${data.nombre}) dado de alta exitosamente!`);
          this.vistaActual = 'listado';
        },
        error: (err) => {
          this.mostrarError(err.error?.mensaje || err.error?.error || 'Error al registrar funcionario.');
        }
      });
      return;
    }

    // Registro de Paciente Clínico
    const payload = {
      email: data.email,
      contrasena: data.contrasena || 'Paciente1234!',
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

    this.pacienteService.registrarPaciente(payload).subscribe({
      next: () => {
        this.mostrarExito('¡Paciente registrado con éxito!');
        this.cargarPacientes();
        this.vistaActual = 'listado';
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || err.error?.error || 'Error al registrar paciente.');
      }
    });
  }

  // ── Triage & Lista de Espera ────────────────────────────────
  cargarTriage() {
    this.triageService.obtenerActivos().subscribe({
      next: (data) => {
        this.listaTriage = data;
      },
      error: () => {
        this.mostrarError('Error al cargar la lista de espera de triage.');
      }
    });
  }

  ingresarTriage(datosIngreso: any) {
    this.triageService.ingresarTriage(datosIngreso).subscribe({
      next: () => {
        this.mostrarExito('Paciente ingresado a Lista de Espera de Triage.');
        this.cargarTriage();
        this.vistaActual = 'triage';
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al ingresar paciente a Triage.');
      }
    });
  }

  iniciarAtencion(item: any) {
    const nombreMedico = this.rolActual === 'Médico' ? 'Dr. Juan Pérez' : 'Médico de Turno';
    this.triageService.iniciarAtencion(item.idListaEspera, { medicoAsignado: nombreMedico, boxAtencion: 'Box 3' }).subscribe({
      next: () => {
        this.mostrarExito(`Atención médica iniciada para ${item.nombrePaciente}.`);
        this.cargarTriage();
      },
      error: (err) => {
        this.mostrarError(err.error?.mensaje || 'Error al iniciar atención.');
      }
    });
  }

  darAltaMedica(evento: { item: any, diagnostico: string }) {
    this.triageService.darAlta(evento.item.idListaEspera, { diagnostico: evento.diagnostico }).subscribe({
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
      },
      error: () => {
        this.mostrarError('Error al cargar reportes y métricas.');
      }
    });

    this.triageService.obtenerTodos().subscribe({
      next: (data) => {
        this.historialTriage = data;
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
    this.router.navigate(['/']);
  }
}
