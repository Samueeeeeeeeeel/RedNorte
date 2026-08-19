import { Component, Input, Output, EventEmitter } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

@Component({
  selector: 'app-triage-tablero',
  imports: [CommonModule, FormsModule],
  templateUrl: './triage-tablero.component.html',
  styleUrl: './triage-tablero.component.scss'
})
export class TriageTableroComponent {
  @Input() listaTriage: any[] = [];
  @Input() pacientes: any[] = [];
  @Input() rolActual: string = 'Administrador';

  @Output() onIngresarTriage = new EventEmitter<any>();
  @Output() onIniciarAtencion = new EventEmitter<any>();
  @Output() onDarAlta = new EventEmitter<{ item: any, diagnostico: string }>();

  filtroUrgenciaTriage: string = 'TODAS';
  busquedaTriage: string = '';

  // Modales
  modalTriageAbierto: boolean = false;
  modalAltaAbierto: boolean = false;
  itemSeleccionadoAlta: any = null;
  diagnosticoAlta: string = '';

  nuevoIngresoTriage: any = {
    rutPaciente: '',
    especialidad: 'Medicina General',
    nivelUrgencia: 'ALTA',
    motivoConsulta: ''
  };

  get triageFiltrado() {
    return this.listaTriage.filter(item => {
      const cumpleUrgencia = this.filtroUrgenciaTriage === 'TODAS' || item.nivelUrgencia === this.filtroUrgenciaTriage;
      const cumpleBusqueda = !this.busquedaTriage.trim() || 
        item.nombrePaciente?.toLowerCase().includes(this.busquedaTriage.toLowerCase()) ||
        item.rutPaciente?.toLowerCase().includes(this.busquedaTriage.toLowerCase()) ||
        item.especialidad?.toLowerCase().includes(this.busquedaTriage.toLowerCase());
      return cumpleUrgencia && cumpleBusqueda;
    });
  }

  abrirModalIngreso(paciente?: any) {
    if (paciente) {
      this.nuevoIngresoTriage.rutPaciente = paciente.rut;
    }
    this.modalTriageAbierto = true;
  }

  cerrarModalIngreso() {
    this.modalTriageAbierto = false;
    this.nuevoIngresoTriage = {
      rutPaciente: '',
      especialidad: 'Medicina General',
      nivelUrgencia: 'ALTA',
      motivoConsulta: ''
    };
  }

  submitIngresoTriage() {
    if (!this.nuevoIngresoTriage.rutPaciente) return;
    this.onIngresarTriage.emit({ ...this.nuevoIngresoTriage });
    this.cerrarModalIngreso();
  }

  iniciarAtencion(item: any) {
    this.onIniciarAtencion.emit(item);
  }

  abrirModalAlta(item: any) {
    this.itemSeleccionadoAlta = item;
    this.diagnosticoAlta = '';
    this.modalAltaAbierto = true;
  }

  cerrarModalAlta() {
    this.modalAltaAbierto = false;
    this.itemSeleccionadoAlta = null;
    this.diagnosticoAlta = '';
  }

  submitAlta() {
    if (!this.itemSeleccionadoAlta || !this.diagnosticoAlta.trim()) return;
    this.onDarAlta.emit({
      item: this.itemSeleccionadoAlta,
      diagnostico: this.diagnosticoAlta.trim()
    });
    this.cerrarModalAlta();
  }
}
