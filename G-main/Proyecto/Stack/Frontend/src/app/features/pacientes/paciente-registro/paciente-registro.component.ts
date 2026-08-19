import { Component, Output, EventEmitter } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

@Component({
  selector: 'app-paciente-registro',
  imports: [CommonModule, FormsModule],
  templateUrl: './paciente-registro.component.html',
  styleUrl: './paciente-registro.component.scss'
})
export class PacienteRegistroComponent {
  @Output() onRegistrar = new EventEmitter<any>();
  @Output() onCancelar = new EventEmitter<void>();

  nuevoPaciente: any = {
    rut: '',
    nombre: '',
    email: '',
    prevision: '',
    grupoSanguineo: '',
    pesoKg: null,
    alturaCm: null,
    alergias: [],
    enfermedadesCronicas: []
  };

  alergiasRegList: string[] = [];
  enfermedadesRegList: string[] = [];
  nuevaAlergiaReg: string = '';
  nuevaEnfermedadReg: string = '';

  erroresRegistro: { [key: string]: string } = {};

  formatearRutIngreso(valor: string) {
    if (!valor) return;
    let limpio = valor.replace(/[^0-9kK]/g, '');
    if (limpio.length > 9) limpio = limpio.substring(0, 9);
    if (limpio.length > 1) {
      const cuerpo = limpio.slice(0, -1);
      const dv = limpio.slice(-1).toUpperCase();
      this.nuevoPaciente.rut = `${cuerpo}-${dv}`;
    } else {
      this.nuevoPaciente.rut = limpio.toUpperCase();
    }
    this.validarRutEnTiempoReal();
  }

  validarRutEnTiempoReal() {
    const rut = this.nuevoPaciente.rut;
    if (!rut) {
      this.erroresRegistro['rut'] = 'El RUT es obligatorio';
      return;
    }
    if (!/^[0-9]+-[0-9kK]{1}$/.test(rut)) {
      this.erroresRegistro['rut'] = 'Formato inválido (Ej: 12345678-9)';
      return;
    }
    const [cuerpo, dv] = rut.split('-');
    let suma = 0;
    let multiplo = 2;
    for (let i = cuerpo.length - 1; i >= 0; i--) {
      suma += parseInt(cuerpo.charAt(i), 10) * multiplo;
      multiplo = multiplo < 7 ? multiplo + 1 : 2;
    }
    const resto = 11 - (suma % 11);
    let dvEsperado = '';
    if (resto === 11) dvEsperado = '0';
    else if (resto === 10) dvEsperado = 'K';
    else dvEsperado = resto.toString();

    if (dv.toUpperCase() !== dvEsperado) {
      this.erroresRegistro['rut'] = 'RUT inválido (Dígito verificador no coincide)';
    } else {
      delete this.erroresRegistro['rut'];
    }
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

  submitRegistro() {
    this.validarRutEnTiempoReal();
    if (this.erroresRegistro['rut']) return;

    this.nuevoPaciente.alergias = [...this.alergiasRegList];
    this.nuevoPaciente.enfermedadesCronicas = [...this.enfermedadesRegList];

    this.onRegistrar.emit({ ...this.nuevoPaciente });
  }

  cancelar() {
    this.onCancelar.emit();
  }
}
