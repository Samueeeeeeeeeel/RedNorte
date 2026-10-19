import { Component, Input, Output, EventEmitter } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { CatalogoClinicoService } from '../../../core/services/catalogo-clinico.service';

@Component({
  selector: 'app-paciente-lista',
  imports: [CommonModule, FormsModule],
  templateUrl: './paciente-lista.component.html',
  styleUrl: './paciente-lista.component.scss'
})
export class PacienteListaComponent {
  @Input() pacientes: any[] = [];
  @Input() medicos: any[] = [];
  @Input() personalAdmision: any[] = [];
  @Input() enfermeras: any[] = [];
  @Input() farmaceuticos: any[] = [];
  @Input() rolActual: string = 'Administrador';

  @Output() onVerDetalle = new EventEmitter<any>();
  @Output() onIngresarTriage = new EventEmitter<any>();
  @Output() onToggleEstado = new EventEmitter<any>();
  @Output() onToggleEstadoUsuario = new EventEmitter<any>();
  @Output() onEditarUsuarioAdmin = new EventEmitter<{ idUsuario: number, payload: any }>();

  tabSeleccionada: 'PACIENTE' | 'MEDICO' | 'ADMISION' | 'ENFERMERA' | 'FARMACEUTICO' = 'PACIENTE';
  terminoBusqueda: string = '';

  // Estado del Modal de Edición Administrativa
  modalEdicionUsuarioAbierto: boolean = false;
  usuarioEnEdicion: any = null;
  formEdicionUsuario = {
    idUsuario: 0,
    rut: '',
    nombre: '',
    email: '',
    especialidades: ['Medicina General'] as string[],
    nuevaContrasena: ''
  };
  errorEdicionUsuario: string = '';

  constructor(public catalogoService: CatalogoClinicoService) {}

  obtenerEspecialidadesArray(especialidadStr?: string): string[] {
    if (!especialidadStr || !especialidadStr.trim()) return ['Medicina General'];
    return especialidadStr.split(',').map(s => s.trim()).filter(Boolean);
  }

  seleccionarTab(tab: 'PACIENTE' | 'MEDICO' | 'ADMISION' | 'ENFERMERA' | 'FARMACEUTICO') {
    this.tabSeleccionada = tab;
    this.terminoBusqueda = '';
  }

  // ── Métricas / KPIs ───────────────────────────────────────
  get totalPacientes() {
    return this.pacientes.length;
  }

  get pacientesActivos() {
    return this.pacientes.filter(p => p.estado).length;
  }

  get totalMedicos() {
    return this.medicos.length;
  }

  get medicosActivos() {
    return this.medicos.filter(m => m.estado).length;
  }

  get totalAdmision() {
    return this.personalAdmision.length;
  }

  get admisionActivos() {
    return this.personalAdmision.filter(a => a.estado).length;
  }

  get totalEnfermeras() {
    return this.enfermeras.length;
  }

  get enfermerasActivas() {
    return this.enfermeras.filter(e => e.estado).length;
  }

  get totalFarmaceuticos() {
    return this.farmaceuticos.length;
  }

  get farmaceuticosActivos() {
    return this.farmaceuticos.filter(f => f.estado).length;
  }

  // ── Listas Filtradas ───────────────────────────────────────
  get pacientesFiltrados() {
    if (!this.terminoBusqueda.trim()) return this.pacientes;
    const busq = this.terminoBusqueda.toLowerCase().trim();
    return this.pacientes.filter(p => 
      (p.rut && p.rut.toLowerCase().includes(busq)) || 
      (p.nombre && p.nombre.toLowerCase().includes(busq)) ||
      (p.email && p.email.toLowerCase().includes(busq))
    );
  }

  get medicosFiltrados() {
    if (!this.terminoBusqueda.trim()) return this.medicos;
    const busq = this.terminoBusqueda.toLowerCase().trim();
    return this.medicos.filter(m => 
      (m.rut && m.rut.toLowerCase().includes(busq)) || 
      (m.nombre && m.nombre.toLowerCase().includes(busq)) ||
      (m.email && m.email.toLowerCase().includes(busq)) ||
      (m.especialidad && m.especialidad.toLowerCase().includes(busq))
    );
  }

  get admisionFiltrados() {
    if (!this.terminoBusqueda.trim()) return this.personalAdmision;
    const busq = this.terminoBusqueda.toLowerCase().trim();
    return this.personalAdmision.filter(a => 
      (a.rut && a.rut.toLowerCase().includes(busq)) || 
      (a.nombre && a.nombre.toLowerCase().includes(busq)) ||
      (a.email && a.email.toLowerCase().includes(busq))
    );
  }

  get enfermerasFiltradas() {
    if (!this.terminoBusqueda.trim()) return this.enfermeras;
    const busq = this.terminoBusqueda.toLowerCase().trim();
    return this.enfermeras.filter(e => 
      (e.rut && e.rut.toLowerCase().includes(busq)) || 
      (e.nombre && e.nombre.toLowerCase().includes(busq)) ||
      (e.email && e.email.toLowerCase().includes(busq))
    );
  }

  get farmaceuticosFiltrados() {
    if (!this.terminoBusqueda.trim()) return this.farmaceuticos;
    const busq = this.terminoBusqueda.toLowerCase().trim();
    return this.farmaceuticos.filter(f => 
      (f.rut && f.rut.toLowerCase().includes(busq)) || 
      (f.nombre && f.nombre.toLowerCase().includes(busq)) ||
      (f.email && f.email.toLowerCase().includes(busq))
    );
  }

  // ── Eventos ───────────────────────────────────────────────
  verDetalle(paciente: any) {
    this.onVerDetalle.emit(paciente);
  }

  ingresarTriage(paciente?: any) {
    this.onIngresarTriage.emit(paciente);
  }

  toggleEstado(paciente: any) {
    this.onToggleEstado.emit(paciente);
  }

  toggleEstadoUsuario(usuario: any) {
    this.onToggleEstadoUsuario.emit(usuario);
  }

  // ── Edición Administrativa de Usuarios ──────────────────────
  abrirModalEdicion(usuario: any) {
    this.usuarioEnEdicion = usuario;
    this.errorEdicionUsuario = '';
    this.formEdicionUsuario = {
      idUsuario: usuario.idUsuario,
      rut: usuario.rut,
      nombre: usuario.nombre || '',
      email: usuario.email || '',
      especialidades: this.obtenerEspecialidadesArray(usuario.especialidad),
      nuevaContrasena: ''
    };
    this.modalEdicionUsuarioAbierto = true;
  }

  toggleEspecialidadEdicion(esp: string) {
    if (this.formEdicionUsuario.especialidades.includes(esp)) {
      if (this.formEdicionUsuario.especialidades.length > 1) {
        this.formEdicionUsuario.especialidades = this.formEdicionUsuario.especialidades.filter(e => e !== esp);
      }
    } else {
      this.formEdicionUsuario.especialidades.push(esp);
    }
  }

  cerrarModalEdicion() {
    this.modalEdicionUsuarioAbierto = false;
    this.usuarioEnEdicion = null;
    this.errorEdicionUsuario = '';
  }

  guardarEdicionUsuario() {
    this.errorEdicionUsuario = '';
    if (!this.formEdicionUsuario.nombre.trim()) {
      this.errorEdicionUsuario = 'El nombre es obligatorio';
      return;
    }
    if (!this.formEdicionUsuario.email.trim() || !this.formEdicionUsuario.email.includes('@')) {
      this.errorEdicionUsuario = 'Ingrese un correo electrónico válido';
      return;
    }
    if (this.formEdicionUsuario.nuevaContrasena && this.formEdicionUsuario.nuevaContrasena.length < 6) {
      this.errorEdicionUsuario = 'La nueva contraseña debe tener al menos 6 caracteres';
      return;
    }

    const payload: any = {
      nombre: this.formEdicionUsuario.nombre.trim(),
      email: this.formEdicionUsuario.email.trim(),
      especialidad: (this.tabSeleccionada === 'MEDICO' || (this.usuarioEnEdicion?.roles && this.usuarioEnEdicion.roles.some((r: string) => r.includes('MEDICO')))) 
        ? this.formEdicionUsuario.especialidades.join(', ') 
        : null,
      nuevaContrasena: this.formEdicionUsuario.nuevaContrasena.trim() || null
    };

    this.onEditarUsuarioAdmin.emit({
      idUsuario: this.formEdicionUsuario.idUsuario,
      payload
    });
    this.cerrarModalEdicion();
  }
}
