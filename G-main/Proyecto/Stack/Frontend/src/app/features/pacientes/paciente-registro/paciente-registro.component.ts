import { Component, Input, Output, EventEmitter } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

import { CatalogoClinicoService } from '../../../core/services/catalogo-clinico.service';

@Component({
  selector: 'app-paciente-registro',
  imports: [CommonModule, FormsModule],
  templateUrl: './paciente-registro.component.html',
  styleUrl: './paciente-registro.component.scss'
})
export class PacienteRegistroComponent {
  @Input() rolActual: string = 'Administrador';
  @Input() registroEnProceso = false;
  @Output() onRegistrar = new EventEmitter<any>();
  @Output() onCancelar = new EventEmitter<void>();

  tipoUsuario: 'PACIENTE' | 'MEDICO' | 'ADMISION' | 'ENFERMERA' | 'FARMACEUTICO' = 'PACIENTE';

  nuevoUsuario: any = {
    rut: '',
    nombre: '',
    email: '',
    contrasena: '',
    prevision: '',
    sexoBiologico: 'FEMENINO',
    especialidad: 'Medicina General'
  };

  especialidadesSeleccionadas: string[] = ['Medicina General'];
  erroresRegistro: { [key: string]: string } = {};

  constructor(public catalogoService: CatalogoClinicoService) {}

  seleccionarTipo(tipo: 'PACIENTE' | 'MEDICO' | 'ADMISION' | 'ENFERMERA' | 'FARMACEUTICO') {
    this.tipoUsuario = tipo;
    this.erroresRegistro = {};
    if (tipo === 'MEDICO') {
      if (!this.nuevoUsuario.contrasena) this.nuevoUsuario.contrasena = 'Medico1234!';
      if (this.especialidadesSeleccionadas.length === 0) {
        this.especialidadesSeleccionadas = ['Medicina General'];
      }
      this.nuevoUsuario.especialidad = this.especialidadesSeleccionadas.join(', ');
    } else if (tipo === 'ADMISION' && !this.nuevoUsuario.contrasena) {
      this.nuevoUsuario.contrasena = 'Admision1234!';
    } else if (tipo === 'ENFERMERA' && !this.nuevoUsuario.contrasena) {
      this.nuevoUsuario.contrasena = 'Enfermera1234!';
    } else if (tipo === 'FARMACEUTICO') {
      if (!this.nuevoUsuario.contrasena) this.nuevoUsuario.contrasena = 'Farmacia1234!';
      this.nuevoUsuario.especialidad = 'Farmacia Hospitalaria & Bodega';
    }
  }

  toggleEspecialidad(esp: string) {
    if (this.especialidadesSeleccionadas.includes(esp)) {
      if (this.especialidadesSeleccionadas.length > 1) {
        this.especialidadesSeleccionadas = this.especialidadesSeleccionadas.filter(e => e !== esp);
      }
    } else {
      this.especialidadesSeleccionadas.push(esp);
    }
    this.nuevoUsuario.especialidad = this.especialidadesSeleccionadas.join(', ');
  }

  formatearRutIngreso(valor: string) {
    if (!valor) return;
    let limpio = valor.replace(/[^0-9kK]/g, '');
    if (limpio.length > 9) limpio = limpio.substring(0, 9);
    if (limpio.length > 1) {
      const cuerpo = limpio.slice(0, -1);
      const dv = limpio.slice(-1).toUpperCase();
      this.nuevoUsuario.rut = `${cuerpo}-${dv}`;
    } else {
      this.nuevoUsuario.rut = limpio.toUpperCase();
    }
    this.validarRutEnTiempoReal();
  }

  validarRutEnTiempoReal() {
    const rut = this.nuevoUsuario.rut;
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

  submitRegistro() {
    this.erroresRegistro = {};
    this.validarRutEnTiempoReal();

    const nombreValido = Boolean(this.nuevoUsuario.nombre?.trim());
    const emailValido = Boolean(this.nuevoUsuario.email?.trim());
    const contrasenaValida = this.tipoUsuario === 'PACIENTE' || Boolean(this.nuevoUsuario.contrasena?.trim());
    const previsionValida = this.tipoUsuario !== 'PACIENTE' || Boolean(this.nuevoUsuario.prevision?.trim());

    if (this.erroresRegistro['rut'] || !nombreValido || !emailValido || !contrasenaValida || !previsionValida) {
      this.mostrarErroresCampos();
      return;
    }

    if (this.tipoUsuario === 'PACIENTE') {
      const payload = {
        tipo: 'PACIENTE',
        rut: this.nuevoUsuario.rut,
        nombre: this.nuevoUsuario.nombre,
        email: this.nuevoUsuario.email,
        prevision: this.nuevoUsuario.prevision,
        sexoBiologico: this.nuevoUsuario.sexoBiologico,
        contrasena: this.nuevoUsuario.contrasena || 'Paciente1234!',
        grupoSanguineo: 'N/R',
        pesoKg: null,
        alturaCm: null,
        alergias: [],
        enfermedadesCronicas: []
      };
      this.onRegistrar.emit(payload);
    } else {
      let rolFinal = 'ROLE_ADMISION';
      let contrasenaDefault = 'Admision1234!';
      let especialidadDefault: string | null = null;

      if (this.tipoUsuario === 'MEDICO') {
        rolFinal = 'ROLE_MEDICO';
        contrasenaDefault = 'Medico1234!';
        especialidadDefault = this.nuevoUsuario.especialidad || 'Medicina General';
      } else if (this.tipoUsuario === 'ENFERMERA') {
        rolFinal = 'ROLE_ENFERMERA';
        contrasenaDefault = 'Enfermera1234!';
        especialidadDefault = 'Triage y Cuidados';
      } else if (this.tipoUsuario === 'FARMACEUTICO') {
        rolFinal = 'ROLE_FARMACEUTICO';
        contrasenaDefault = 'Farmacia1234!';
        especialidadDefault = 'Farmacia Hospitalaria & Bodega';
      }

      const payload = {
        tipo: this.tipoUsuario,
        rol: rolFinal,
        rut: this.nuevoUsuario.rut,
        nombre: this.nuevoUsuario.nombre,
        email: this.nuevoUsuario.email,
        especialidad: especialidadDefault,
        contrasena: this.nuevoUsuario.contrasena || contrasenaDefault
      };
      this.onRegistrar.emit(payload);
    }
  }

  cancelar() {
    this.onCancelar.emit();
  }

  private mostrarErroresCampos() {
    if (!this.nuevoUsuario.nombre?.trim()) {
      this.erroresRegistro['nombre'] = 'El nombre es obligatorio';
    } else if (!/^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ.\s]+$/.test(this.nuevoUsuario.nombre.trim())) {
      this.erroresRegistro['nombre'] = 'Ingresa un nombre válido (solo letras)';
    }

    if (!this.nuevoUsuario.email?.trim()) {
      this.erroresRegistro['email'] = 'El correo es obligatorio';
    } else if (!/^[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}$/.test(this.nuevoUsuario.email.trim())) {
      this.erroresRegistro['email'] = 'Ingresa un correo válido con @';
    }

    if (this.tipoUsuario !== 'PACIENTE' && (this.nuevoUsuario.contrasena?.length || 0) < 6) {
      this.erroresRegistro['contrasena'] = 'La contraseña debe tener al menos 6 caracteres';
    }

    if (this.tipoUsuario === 'PACIENTE' && !this.nuevoUsuario.prevision) {
      this.erroresRegistro['prevision'] = 'Selecciona una previsión';
    }
  }
}
