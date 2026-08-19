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
  @Input() rolActual: string = 'Administrador';

  @Output() onVerDetalle = new EventEmitter<any>();
  @Output() onIngresarTriage = new EventEmitter<any>();
  @Output() onToggleEstado = new EventEmitter<any>();

  terminoBusqueda: string = '';

  get totalPacientes() {
    return this.pacientes.length;
  }

  get pacientesActivos() {
    return this.pacientes.filter(p => p.estado).length;
  }

  get pacientesFiltrados() {
    if (!this.terminoBusqueda.trim()) return this.pacientes;
    const busq = this.terminoBusqueda.toLowerCase().trim();
    return this.pacientes.filter(p => 
      p.rut.toLowerCase().includes(busq) || 
      p.nombre.toLowerCase().includes(busq)
    );
  }

  verDetalle(paciente: any) {
    this.onVerDetalle.emit(paciente);
  }

  ingresarTriage(paciente?: any) {
    this.onIngresarTriage.emit(paciente);
  }

  toggleEstado(paciente: any) {
    this.onToggleEstado.emit(paciente);
  }
}
