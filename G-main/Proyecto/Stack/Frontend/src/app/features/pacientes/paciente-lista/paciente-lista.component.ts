import { Component, Input, Output, EventEmitter } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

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
  @Input() rolActual: string = 'Administrador';

  @Output() onVerDetalle = new EventEmitter<any>();
  @Output() onIngresarTriage = new EventEmitter<any>();
  @Output() onToggleEstado = new EventEmitter<any>();
  @Output() onToggleEstadoUsuario = new EventEmitter<any>();

  tabSeleccionada: 'PACIENTE' | 'MEDICO' | 'ADMISION' = 'PACIENTE';
  terminoBusqueda: string = '';

  seleccionarTab(tab: 'PACIENTE' | 'MEDICO' | 'ADMISION') {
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
      (m.email && m.email.toLowerCase().includes(busq))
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
}
