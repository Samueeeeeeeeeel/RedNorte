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
  copiaOriginal: any = null;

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

  get iniciales(): string {
    if (!this.paciente?.nombre) return 'P';
    const partes = this.paciente.nombre.trim().split(' ');
    if (partes.length >= 2) {
      return (partes[0].charAt(0) + partes[1].charAt(0)).toUpperCase();
    }
    return partes[0].substring(0, 2).toUpperCase();
  }

  get imcValor(): number | null {
    const peso = this.paciente?.pesoKg;
    const altura = this.paciente?.alturaCm;
    if (peso && altura && altura > 0) {
      const alturaMetros = altura / 100;
      const imc = peso / (alturaMetros * alturaMetros);
      return Math.round(imc * 10) / 10;
    }
    return null;
  }

  get imcClasificacion(): { texto: string; clase: string } | null {
    const imc = this.imcValor;
    if (imc === null) return null;
    if (imc < 18.5) return { texto: 'Bajo Peso', clase: 'bajo' };
    if (imc < 25.0) return { texto: 'Normal', clase: 'normal' };
    if (imc < 30.0) return { texto: 'Sobrepeso', clase: 'sobrepeso' };
    return { texto: 'Obesidad', clase: 'obesidad' };
  }

  activarEdicion() {
    this.copiaOriginal = JSON.parse(JSON.stringify(this.paciente));
    this.modoEdicion = true;
    this.alergiasEditList = this.paciente.alergias ? [...this.paciente.alergias] : [];
    this.enfermedadesEditList = this.paciente.enfermedadesCronicas ? [...this.paciente.enfermedadesCronicas] : [];
  }

  cancelarEdicion() {
    if (this.copiaOriginal) {
      Object.assign(this.paciente, this.copiaOriginal);
    }
    this.modoEdicion = false;
    this.alergiasEditList = this.paciente.alergias ? [...this.paciente.alergias] : [];
    this.enfermedadesEditList = this.paciente.enfermedadesCronicas ? [...this.paciente.enfermedadesCronicas] : [];
  }

  agregarAlergia() {
    if (this.nuevaAlergia.trim()) {
      if (!this.alergiasEditList.includes(this.nuevaAlergia.trim())) {
        this.alergiasEditList.push(this.nuevaAlergia.trim());
      }
      this.nuevaAlergia = '';
    }
  }

  removerAlergia(index: number) {
    this.alergiasEditList.splice(index, 1);
  }

  agregarEnfermedad() {
    if (this.nuevaEnfermedad.trim()) {
      if (!this.enfermedadesEditList.includes(this.nuevaEnfermedad.trim())) {
        this.enfermedadesEditList.push(this.nuevaEnfermedad.trim());
      }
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
