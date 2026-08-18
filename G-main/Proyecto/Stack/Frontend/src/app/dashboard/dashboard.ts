import { Component, OnInit, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Router } from '@angular/router';

@Component({
  selector: 'app-dashboard',
  imports: [CommonModule, FormsModule],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard implements OnInit {
  // Variable para controlar qué pantalla se ve
  vistaActual: 'listado' | 'registro' | 'detalle' | 'triage' | 'reportes' = 'listado';

  mensajeError: string = '';
  mensajeExito: string = '';

  // Variable para saber quién inició sesión
  rolActual: string = 'Administrador';

  // Variable para guardar el paciente que estamos mirando
  pacienteSeleccionado: any = null;

  // Variable para controlar si estamos editando la ficha
  modoEdicion: boolean = false;

  alergiasEditList: string[] = [];
  enfermedadesEditList: string[] = [];
  nuevaAlergia: string = '';
  nuevaEnfermedad: string = '';

  alergiasRegList: string[] = [];
  enfermedadesRegList: string[] = [];
  nuevaAlergiaReg: string = '';
  nuevaEnfermedadReg: string = '';

  // Lista de pacientes real desde el backend
  pacientes: any[] = [];

  // Término de búsqueda para filtrar la tabla
  terminoBusqueda: string = '';

  // Objeto temporal para guardar los datos del formulario de registro
  nuevoPaciente: any = {
    rut: '',
    nombre: '',
    email: '',
    prevision: '',
    pesoKg: null,
    alturaCm: null,
    grupoSanguineo: '',
    alergias: '',
    enfermedadesCronicas: ''
  };

  // Variables para mostrar errores debajo de los campos de texto
  erroresRegistro = {
    rut: '',
    nombre: '',
    email: '',
    pesoKg: '',
    alturaCm: '',
    prevision: '',
    grupoSanguineo: ''
  };
  erroresEdicion = {
    pesoKg: '',
    alturaCm: ''
  };

  // ══════════════════════════════════════════════════════════════
  //   PROCESO: TRIAGE Y LISTA DE ESPERA
  // ══════════════════════════════════════════════════════════════
  listaTriage: any[] = [];
  historialTriage: any[] = [];
  filtroUrgenciaTriage: string = 'TODAS';
  filtroEspecialidadTriage: string = 'TODAS';
  busquedaTriage: string = '';

  modalTriageAbierto: boolean = false;
  modalAltaAbierto: boolean = false;
  itemTriageSeleccionado: any = null;

  nuevoIngresoTriage = {
    rutPaciente: '',
    especialidad: 'Medicina General',
    nivelUrgencia: 'ALTA',
    motivoConsulta: ''
  };

  datosAtencion = {
    diagnostico: '',
    observaciones: '',
    medicoTratante: ''
  };

  // ══════════════════════════════════════════════════════════════
  //   REPORTE Y ESTADÍSTICAS POR PANTALLA
  // ══════════════════════════════════════════════════════════════
  reportesData: any = {
    totalPacientes: 0,
    pacientesActivos: 0,
    totalEnEspera: 0,
    totalEnAtencion: 0,
    totalAtendidos: 0,
    tiempoPromedioEsperaMinutos: 0,
    distribucionPorUrgencia: { ALTA: 0, MEDIA: 0, BAJA: 0 },
    distribucionPorPrevision: {},
    distribucionPorEspecialidad: {}
  };

  // Calculan automáticamente las estadísticas para el panel superior
  get totalPacientes() {
    return this.pacientes.length;
  }

  get pacientesActivos() {
    return this.pacientes.filter(p => p.estado).length;
  }

  // Devuelve la lista filtrada según lo que se escriba en el buscador
  get pacientesFiltrados() {
    if (!this.terminoBusqueda.trim()) return this.pacientes;
    const busqueda = this.terminoBusqueda.toLowerCase().trim();
    return this.pacientes.filter(p => 
      p.rut.toLowerCase().includes(busqueda) || 
      p.nombre.toLowerCase().includes(busqueda)
    );
  }

  // Lista de triage filtrada por urgencia, especialidad y búsqueda
  get triageFiltrado() {
    return this.listaTriage.filter(item => {
      const cumpleUrgencia = this.filtroUrgenciaTriage === 'TODAS' || item.nivelUrgencia === this.filtroUrgenciaTriage;
      const cumpleEspecialidad = this.filtroEspecialidadTriage === 'TODAS' || item.especialidad === this.filtroEspecialidadTriage;
      const busq = this.busquedaTriage.toLowerCase().trim();
      const cumpleBusqueda = !busq || 
        item.nombrePaciente?.toLowerCase().includes(busq) || 
        item.rutPaciente?.toLowerCase().includes(busq) ||
        item.motivoConsulta?.toLowerCase().includes(busq);
      return cumpleUrgencia && cumpleEspecialidad && cumpleBusqueda;
    });
  }

  // Obtenemos el token guardado en el login para enviarlo en cada petición
  private getHttpOptions() {
    const token = localStorage.getItem('token_clinica');
    return {
      headers: new HttpHeaders({
        'Authorization': `Bearer ${token}`
      })
    };
  }

  constructor(private http: HttpClient, private cdr: ChangeDetectorRef, private router: Router) {}

  ngOnInit() {
    // Leemos el rol guardado en la sesión
    const guardado = localStorage.getItem('portalSeleccionado');
    if (guardado) {
      this.rolActual = guardado;
    }
    
    // Cargar pacientes reales al iniciar el Dashboard
    this.cargarPacientes();
    this.cargarTriage();
  }

  cargarPacientes() {
    this.http.get<any[]>('http://localhost:8080/api/pacientes', this.getHttpOptions()).subscribe({
      next: (data) => {
        this.pacientes = data.map(p => ({
          rut: p.rut,
          nombre: p.nombre,
          email: p.email,
          prevision: p.prevision,
          estado: p.estado,
          grupoSanguineo: p.datosClinicosSensibles?.grupoSanguineo || '',
          pesoKg: p.datosClinicosSensibles?.pesoKg || null,
          alturaCm: p.datosClinicosSensibles?.alturaCm || null,
          alergias: p.datosClinicosSensibles?.alergias || [],
          enfermedadesCronicas: p.datosClinicosSensibles?.enfermedadesCronicas || []
        }));
        this.cdr.detectChanges();
      },
      error: (error) => {
        console.error('Error al cargar pacientes:', error);
        this.mensajeError = 'Error al cargar pacientes';
      }
    });
  }

  cambiarVista(vista: 'listado' | 'registro' | 'detalle' | 'triage' | 'reportes') {
    this.vistaActual = vista;
    this.mensajeError = '';
    this.mensajeExito = '';

    if (vista === 'listado') {
      this.cargarPacientes();
    } else if (vista === 'triage') {
      this.cargarTriage();
    } else if (vista === 'reportes') {
      this.cargarReportes();
      this.cargarHistorialTriage();
    } else if (vista === 'registro') {
      this.erroresRegistro = { rut: '', nombre: '', email: '', pesoKg: '', alturaCm: '', prevision: '', grupoSanguineo: '' };
    }
  }

  // ══════════════════════════════════════════════════════════════
  //   CRUD: ACTIVAR / DESACTIVAR PACIENTE (DELETE LÓGICO)
  // ══════════════════════════════════════════════════════════════
  toggleEstadoPaciente(paciente: any) {
    const accion = paciente.estado ? 'desactivar' : 'activar';
    const confirmacion = confirm(`¿Estás seguro de que deseas ${accion} al paciente ${paciente.nombre} (${paciente.rut})?`);
    if (!confirmacion) return;

    const endpoint = `http://localhost:8080/api/pacientes/rut/${paciente.rut}/${accion}`;
    this.http.patch<any>(endpoint, {}, this.getHttpOptions()).subscribe({
      next: (res) => {
        paciente.estado = !paciente.estado;
        this.mensajeExito = res.mensaje || `Paciente ${paciente.nombre} ${accion}do exitosamente.`;
        setTimeout(() => this.mensajeExito = '', 4000);
        this.cdr.detectChanges();
      },
      error: (err) => {
        alert('Error al cambiar estado del paciente: ' + (err.error?.mensaje || err.error?.error || 'Error desconocido'));
      }
    });
  }

  // ══════════════════════════════════════════════════════════════
  //   PROCESO: GESTIÓN DE TRIAGE Y LISTA DE ESPERA
  // ══════════════════════════════════════════════════════════════
  cargarTriage() {
    this.http.get<any[]>('http://localhost:8080/api/triage/activos', this.getHttpOptions()).subscribe({
      next: (data) => {
        this.listaTriage = data;
        this.cdr.detectChanges();
      },
      error: (err) => console.error('Error al cargar lista de triage:', err)
    });
  }

  cargarHistorialTriage() {
    this.http.get<any[]>('http://localhost:8080/api/triage/todos', this.getHttpOptions()).subscribe({
      next: (data) => {
        this.historialTriage = data;
        this.cdr.detectChanges();
      },
      error: (err) => console.error('Error al cargar historial de triage:', err)
    });
  }

  abrirModalIngresoTriage(paciente?: any) {
    if (paciente) {
      this.nuevoIngresoTriage.rutPaciente = paciente.rut;
    } else {
      this.nuevoIngresoTriage.rutPaciente = this.pacientes.length > 0 ? this.pacientes[0].rut : '';
    }
    this.nuevoIngresoTriage.especialidad = 'Medicina General';
    this.nuevoIngresoTriage.nivelUrgencia = 'ALTA';
    this.nuevoIngresoTriage.motivoConsulta = '';
    this.modalTriageAbierto = true;
  }

  cerrarModalTriage() {
    this.modalTriageAbierto = false;
  }

  guardarIngresoTriage() {
    if (!this.nuevoIngresoTriage.rutPaciente || !this.nuevoIngresoTriage.especialidad) {
      alert('Por favor selecciona el paciente y la especialidad requerida.');
      return;
    }

    this.http.post<any>('http://localhost:8080/api/triage/ingreso', this.nuevoIngresoTriage, this.getHttpOptions()).subscribe({
      next: (res) => {
        this.modalTriageAbierto = false;
        this.mensajeExito = `Paciente ${res.nombrePaciente} ingresado a Lista de Espera con Urgencia ${res.nivelUrgencia}.`;
        setTimeout(() => this.mensajeExito = '', 4000);
        this.cargarTriage();
        if (this.vistaActual !== 'triage') {
          this.cambiarVista('triage');
        }
      },
      error: (err) => {
        alert('Error al ingresar a Triage:\n' + (err.error?.mensaje || err.error?.error || 'Verifique que el paciente esté activo'));
      }
    });
  }

  iniciarAtencion(item: any) {
    const confirmacion = confirm(`¿Iniciar atención médica para el paciente ${item.nombrePaciente}?`);
    if (!confirmacion) return;

    const medico = this.rolActual === 'Médico' ? 'Dr. Juan Pérez' : 'Personal Clínico';
    const payload = { medicoTratante: medico, observaciones: 'Atención iniciada en box clínico' };

    this.http.put<any>(`http://localhost:8080/api/triage/${item.idListaEspera}/atender`, payload, this.getHttpOptions()).subscribe({
      next: (res) => {
        item.estado = 'EN_ATENCION';
        item.medicoTratante = medico;
        this.mensajeExito = `Atención iniciada para ${item.nombrePaciente}.`;
        setTimeout(() => this.mensajeExito = '', 4000);
        this.cargarTriage();
      },
      error: (err) => alert('Error al iniciar atención: ' + (err.error?.mensaje || 'Error desconocido'))
    });
  }

  abrirModalAlta(item: any) {
    this.itemTriageSeleccionado = item;
    this.datosAtencion = {
      diagnostico: item.diagnostico || '',
      observaciones: item.observaciones || '',
      medicoTratante: item.medicoTratante || (this.rolActual === 'Médico' ? 'Dr. Juan Pérez' : 'Personal Médico')
    };
    this.modalAltaAbierto = true;
  }

  cerrarModalAlta() {
    this.modalAltaAbierto = false;
    this.itemTriageSeleccionado = null;
  }

  confirmarAlta() {
    if (!this.itemTriageSeleccionado) return;
    if (!this.datosAtencion.diagnostico.trim()) {
      alert('Es obligatorio ingresar el diagnóstico médico para dar de alta.');
      return;
    }

    this.http.put<any>(`http://localhost:8080/api/triage/${this.itemTriageSeleccionado.idListaEspera}/alta`, this.datosAtencion, this.getHttpOptions()).subscribe({
      next: (res) => {
        this.modalAltaAbierto = false;
        this.mensajeExito = `Paciente ${res.nombrePaciente} dado de alta exitosamente. Proceso completado.`;
        setTimeout(() => this.mensajeExito = '', 4000);
        this.cargarTriage();
      },
      error: (err) => alert('Error al registrar alta: ' + (err.error?.mensaje || 'Error desconocido'))
    });
  }

  // ══════════════════════════════════════════════════════════════
  //   REPORTE Y ESTADÍSTICAS
  // ══════════════════════════════════════════════════════════════
  cargarReportes() {
    this.http.get<any>('http://localhost:8080/api/triage/reportes', this.getHttpOptions()).subscribe({
      next: (data) => {
        this.reportesData = data;
        this.cdr.detectChanges();
      },
      error: (err) => console.error('Error al cargar reportes:', err)
    });
  }

  // Obtiene llaves de un objeto para iterar en plantillas (@for)
  objectKeys(obj: any): string[] {
    return obj ? Object.keys(obj) : [];
  }

  // Formatea el RUT automáticamente (ej: 123456789 -> 12345678-9)
  formatearRutIngreso(valor: string) {
    if (!valor) {
      this.nuevoPaciente.rut = '';
      return;
    }
    let rutLimpio = valor.replace(/[^0-9kK]/g, '').toUpperCase();
    if (rutLimpio.length > 1) {
      const cuerpo = rutLimpio.slice(0, -1);
      const dv = rutLimpio.slice(-1);
      this.nuevoPaciente.rut = `${cuerpo}-${dv}`;
    } else {
      this.nuevoPaciente.rut = rutLimpio;
    }
  }

  verDetalle(paciente: any) {
    this.pacienteSeleccionado = paciente;
    this.modoEdicion = false;
    this.cambiarVista('detalle');
  }

  activarEdicion() {
    this.modoEdicion = true;
    this.erroresEdicion = { pesoKg: '', alturaCm: '' };
    this.alergiasEditList = this.pacienteSeleccionado.alergias ? [...this.pacienteSeleccionado.alergias] : [];
    this.enfermedadesEditList = this.pacienteSeleccionado.enfermedadesCronicas ? [...this.pacienteSeleccionado.enfermedadesCronicas] : [];
    this.nuevaAlergia = '';
    this.nuevaEnfermedad = '';
  }

  agregarAlergia() {
    if (this.nuevaAlergia.trim()) {
      this.alergiasEditList.push(this.nuevaAlergia.trim());
      this.nuevaAlergia = '';
    }
  }

  removerAlergia(index: number) {
    this.alergiasEditList.splice(index, 1);
  }

  agregarEnfermedad() {
    if (this.nuevaEnfermedad.trim()) {
      this.enfermedadesEditList.push(this.nuevaEnfermedad.trim());
      this.nuevaEnfermedad = '';
    }
  }

  removerEnfermedad(index: number) {
    this.enfermedadesEditList.splice(index, 1);
  }

  guardarEdicion() {
    this.erroresEdicion = { pesoKg: '', alturaCm: '' };
    let hasError = false;

    if (this.pacienteSeleccionado.pesoKg === null || this.pacienteSeleccionado.pesoKg === undefined || this.pacienteSeleccionado.pesoKg === '') {
      this.erroresEdicion.pesoKg = 'Falta información: El peso es obligatorio.';
      hasError = true;
    } else {
      const pesoStrEdit = this.pacienteSeleccionado.pesoKg.toString();
      if (this.pacienteSeleccionado.pesoKg <= 0 || this.pacienteSeleccionado.pesoKg >= 1000) {
        this.erroresEdicion.pesoKg = 'Formato incorrecto: El peso debe ser mayor a 0 y menor a 1000 kg.';
        hasError = true;
      } else if (!/^\d+(\.\d{1})?$/.test(pesoStrEdit)) {
        this.erroresEdicion.pesoKg = 'Formato incorrecto: El peso solo puede tener hasta un decimal (Ejemplo: 78.7).';
        hasError = true;
      }
    }

    if (this.pacienteSeleccionado.alturaCm === null || this.pacienteSeleccionado.alturaCm === undefined || this.pacienteSeleccionado.alturaCm === '') {
      this.erroresEdicion.alturaCm = 'Falta información: La altura es obligatoria.';
      hasError = true;
    } else {
      const alturaEdit = Number(this.pacienteSeleccionado.alturaCm);
      if (alturaEdit < 2 || alturaEdit > 250) {
        this.erroresEdicion.alturaCm = 'Formato incorrecto: La altura debe ser mínimo 2 cm y máximo 250 cm.';
        hasError = true;
      } else if (!Number.isInteger(alturaEdit)) {
        this.erroresEdicion.alturaCm = 'Formato incorrecto: La altura debe ser un número entero en centímetros, sin decimales (Ejemplo: 175).';
        hasError = true;
      }
    }

    if (hasError) return;

    this.modoEdicion = false;
    this.pacienteSeleccionado.alergias = [...this.alergiasEditList];
    this.pacienteSeleccionado.enfermedadesCronicas = [...this.enfermedadesEditList];

    const payload = {
      prevision: this.pacienteSeleccionado.prevision,
      email: this.pacienteSeleccionado.email,
      datosClinicosSensibles: {
        grupoSanguineo: this.pacienteSeleccionado.grupoSanguineo,
        pesoKg: this.pacienteSeleccionado.pesoKg,
        alturaCm: this.pacienteSeleccionado.alturaCm,
        alergias: this.pacienteSeleccionado.alergias,
        enfermedadesCronicas: this.pacienteSeleccionado.enfermedadesCronicas
      }
    };

    this.http.put(`http://localhost:8080/api/pacientes/rut/${this.pacienteSeleccionado.rut}/clinicos`, payload, this.getHttpOptions()).subscribe({
      next: (res) => {
        this.mensajeExito = 'Ficha clínica actualizada exitosamente.';
        setTimeout(() => this.mensajeExito = '', 4000);
        this.cargarPacientes();
      },
      error: (err) => alert('Hubo un error al guardar los cambios en la BD.')
    });
  }

  agregarAlergiaReg() {
    if (this.nuevaAlergiaReg.trim()) {
      this.alergiasRegList.push(this.nuevaAlergiaReg.trim());
      this.nuevaAlergiaReg = '';
    }
  }

  removerAlergiaReg(index: number) {
    this.alergiasRegList.splice(index, 1);
  }

  agregarEnfermedadReg() {
    if (this.nuevaEnfermedadReg.trim()) {
      this.enfermedadesRegList.push(this.nuevaEnfermedadReg.trim());
      this.nuevaEnfermedadReg = '';
    }
  }

  removerEnfermedadReg(index: number) {
    this.enfermedadesRegList.splice(index, 1);
  }

  registrar() {
    this.erroresRegistro = { rut: '', nombre: '', email: '', pesoKg: '', alturaCm: '', prevision: '', grupoSanguineo: '' };
    let hasError = false;
    
    const rutLimpio = this.nuevoPaciente.rut ? this.nuevoPaciente.rut.trim() : '';
    if (rutLimpio === '') {
      this.erroresRegistro.rut = 'Falta información: El RUT es obligatorio.';
      hasError = true;
    } else {
      const rutRegex = /^([0-9]{7,8}-[0-9kK]{1})$/;
      if (!rutRegex.test(rutLimpio)) {
        this.erroresRegistro.rut = 'Formato incorrecto: El RUT debe escribirse sin puntos y con guión (Ejemplo: 12345678-9).';
        hasError = true;
      }
    }

    const nombreLimpio = this.nuevoPaciente.nombre ? this.nuevoPaciente.nombre.trim() : '';
    if (nombreLimpio === '') {
      this.erroresRegistro.nombre = 'Falta información: El nombre es obligatorio.';
      hasError = true;
    } else {
      const nombreRegex = /^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\s]+$/;
      if (!nombreRegex.test(nombreLimpio)) {
        this.erroresRegistro.nombre = 'Formato incorrecto: El nombre solo debe contener letras.';
        hasError = true;
      }
    }

    if (!this.nuevoPaciente.email || !this.nuevoPaciente.email.includes('@')) {
      this.erroresRegistro.email = 'Formato incorrecto: Debes ingresar un correo electrónico válido.';
      hasError = true;
    }

    if (this.nuevoPaciente.pesoKg === null || this.nuevoPaciente.pesoKg === undefined || this.nuevoPaciente.pesoKg === '') {
      this.erroresRegistro.pesoKg = 'Falta información: El peso es obligatorio.';
      hasError = true;
    } else {
      const pesoStr = this.nuevoPaciente.pesoKg.toString();
      if (this.nuevoPaciente.pesoKg <= 0 || this.nuevoPaciente.pesoKg >= 1000) {
        this.erroresRegistro.pesoKg = 'Formato incorrecto: El peso debe ser mayor a 0 y menor a 1000 kg.';
        hasError = true;
      } else if (!/^\d+(\.\d{1})?$/.test(pesoStr)) {
        this.erroresRegistro.pesoKg = 'Formato incorrecto: El peso solo puede tener hasta un decimal (Ejemplo: 78.7).';
        hasError = true;
      }
    }

    if (this.nuevoPaciente.alturaCm === null || this.nuevoPaciente.alturaCm === undefined || this.nuevoPaciente.alturaCm === '') {
      this.erroresRegistro.alturaCm = 'Falta información: La altura es obligatoria.';
      hasError = true;
    } else {
      const altura = Number(this.nuevoPaciente.alturaCm);
      if (altura < 2 || altura > 250) {
        this.erroresRegistro.alturaCm = 'Formato incorrecto: La altura debe ser mínimo 2 cm y máximo 250 cm.';
        hasError = true;
      } else if (!Number.isInteger(altura)) {
        this.erroresRegistro.alturaCm = 'Formato incorrecto: La altura debe ser un número entero en centímetros, sin decimales (Ejemplo: 175).';
        hasError = true;
      }
    }

    if (!this.nuevoPaciente.prevision || this.nuevoPaciente.prevision === '') {
      this.erroresRegistro.prevision = 'Falta información: Selecciona una previsión médica.';
      hasError = true;
    }

    if (!this.nuevoPaciente.grupoSanguineo || this.nuevoPaciente.grupoSanguineo === '') {
      this.erroresRegistro.grupoSanguineo = 'Falta información: Selecciona un grupo sanguíneo.';
      hasError = true;
    }

    if (hasError) return;

    const payload = {
      rut: rutLimpio,
      nombre: this.nuevoPaciente.nombre,
      email: this.nuevoPaciente.email,
      contrasena: 'Paciente1234!',
      prevision: this.nuevoPaciente.prevision,
      datosClinicosSensibles: {
        grupoSanguineo: this.nuevoPaciente.grupoSanguineo,
        pesoKg: this.nuevoPaciente.pesoKg,
        alturaCm: this.nuevoPaciente.alturaCm,
        alergias: this.alergiasRegList,
        enfermedadesCronicas: this.enfermedadesRegList
      }
    };

    this.http.post('http://localhost:8080/api/auth/registro', payload, this.getHttpOptions()).subscribe({
      next: (res) => {
        this.mensajeExito = 'Paciente registrado exitosamente.';
        setTimeout(() => this.mensajeExito = '', 4000);
        this.cargarPacientes();
        this.nuevoPaciente = { rut: '', nombre: '', email: '', prevision: '', pesoKg: null, alturaCm: null, grupoSanguineo: '' };
        this.alergiasRegList = [];
        this.enfermedadesRegList = [];
        this.cambiarVista('listado');
      },
      error: (err) => {
        let mensajeDetallado = 'Hubo un error al registrar. Es posible que el RUT o Correo ya estén ocupados.';
        if (err.error) {
          if (typeof err.error === 'string') {
            mensajeDetallado = err.error;
          } else if (err.error.errors && Array.isArray(err.error.errors)) {
            mensajeDetallado = err.error.errors.map((e: any) => e.defaultMessage || 'Dato inválido').join('\n');
          } else if (err.error.mensaje) {
            mensajeDetallado = err.error.mensaje;
          } else if (err.error.error) {
            mensajeDetallado = err.error.error;
          }
        }
        alert('Error al registrar:\n' + mensajeDetallado);
      }
    });
  }

  cerrarSesion() {
    localStorage.removeItem('token_clinica');
    this.router.navigate(['/']);
  }
}
