import { Component, Input, Output, EventEmitter, OnChanges, SimpleChanges } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

@Component({
  selector: 'app-paciente-detalle',
  imports: [CommonModule, FormsModule],
  templateUrl: './paciente-detalle.component.html',
  styleUrl: './paciente-detalle.component.scss'
})
export class PacienteDetalleComponent implements OnChanges {
  @Input() paciente: any = null;
  @Input() rolActual: string = 'Administrador';

  @Output() onVolver = new EventEmitter<void>();
  @Output() onDerivarTriage = new EventEmitter<any>();
  @Output() onGuardar = new EventEmitter<any>();

  modoEdicion: boolean = false;
  alergiasEditList: string[] = [];
  enfermedadesEditList: string[] = [];
  nuevaAlergia: string = '';
  nuevaEnfermedad: string = '';

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['paciente'] && this.paciente) {
      this.modoEdicion = false;
      this.alergiasEditList = this.paciente.alergias ? [...this.paciente.alergias] : [];
      this.enfermedadesEditList = this.paciente.enfermedadesCronicas ? [...this.paciente.enfermedadesCronicas] : [];
    }
  }

  activarEdicion() {
    this.modoEdicion = true;
    this.alergiasEditList = this.paciente.alergias ? [...this.paciente.alergias] : [];
    this.enfermedadesEditList = this.paciente.enfermedadesCronicas ? [...this.paciente.enfermedadesCronicas] : [];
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
    this.paciente.alergias = [...this.alergiasEditList];
    this.paciente.enfermedadesCronicas = [...this.enfermedadesEditList];
    this.modoEdicion = false;
    this.onGuardar.emit(this.paciente);
  }

  volver() {
    this.onVolver.emit();
  }

  derivarTriage() {
    this.onDerivarTriage.emit(this.paciente);
  }
}
