import { Component, Input, Output, EventEmitter, OnChanges, SimpleChanges } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { CatalogoClinicoService, DiagnosticoCIE10, FarmacoCatalogo, CategoriaAlergias, SintomaGuia } from '../../../core/services/catalogo-clinico.service';

export interface FarmacoItem {
  principioActivo: string;
  dosis: string;
  frecuencia: string;
}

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

  // Listas de edición
  alergiasEditList: string[] = [];
  niegaAlergias: boolean = false;
  enfermedadesEditList: string[] = [];
  farmacosEditList: FarmacoItem[] = [];
  sintomasGuiaEditList: string[] = [];
  relatoAnamnesis: string = '';

  // Typeahead CIE-10
  busquedaCIE10: string = '';
  cie10Sugerencias: DiagnosticoCIE10[] = [];
  mostrarDropdownCIE10: boolean = false;

  // Alergias
  categoriaAlergiaActiva: string = 'Medicamentos';
  nuevaAlergiaPersonalizada: string = '';

  // Fármacos Habituales
  nuevoFarmaco: FarmacoItem = {
    principioActivo: '',
    dosis: '',
    frecuencia: ''
  };
  farmacoSeleccionadoCatalogo: FarmacoCatalogo | null = null;
  dosisPersonalizada: boolean = false;

  constructor(public catalogoService: CatalogoClinicoService) {}

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['paciente'] && this.paciente) {
      this.modoEdicion = false;
      this.inicializarCamposEdicion();
    }
  }

  inicializarCamposEdicion() {
    this.alergiasEditList = Array.isArray(this.paciente?.alergias) ? [...this.paciente.alergias] : [];
    this.niegaAlergias = this.paciente?.niegaAlergias === true;
    this.enfermedadesEditList = Array.isArray(this.paciente?.enfermedadesCronicas) ? [...this.paciente.enfermedadesCronicas] : [];
    this.farmacosEditList = Array.isArray(this.paciente?.farmacosHabituales) 
      ? JSON.parse(JSON.stringify(this.paciente.farmacosHabituales)) 
      : [];
    this.sintomasGuiaEditList = Array.isArray(this.paciente?.sintomasGuia) ? [...this.paciente.sintomasGuia] : [];
    this.relatoAnamnesis = this.paciente?.relatoAnamnesis || '';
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
    this.inicializarCamposEdicion();
    this.busquedaCIE10 = '';
    this.mostrarDropdownCIE10 = false;
  }

  cancelarEdicion() {
    if (this.copiaOriginal) {
      Object.assign(this.paciente, this.copiaOriginal);
    }
    this.modoEdicion = false;
    this.inicializarCamposEdicion();
  }

  // ── 1. Typeahead CIE-10 ──────────────────────────────────────────
  filtrarCIE10() {
    if (!this.busquedaCIE10.trim()) {
      this.cie10Sugerencias = [];
      this.mostrarDropdownCIE10 = false;
      return;
    }
    this.cie10Sugerencias = this.catalogoService.buscarCIE10(this.busquedaCIE10);
    this.mostrarDropdownCIE10 = this.cie10Sugerencias.length > 0;
  }

  seleccionarCIE10(diag: DiagnosticoCIE10) {
    const etiqueta = `[${diag.codigo}] ${diag.nombre}`;
    if (!this.enfermedadesEditList.includes(etiqueta)) {
      this.enfermedadesEditList.push(etiqueta);
    }
    this.busquedaCIE10 = '';
    this.cie10Sugerencias = [];
    this.mostrarDropdownCIE10 = false;
  }

  removerEnfermedad(index: number) {
    this.enfermedadesEditList.splice(index, 1);
  }

  // ── 2. Alergias Categorizadas & NKDA ─────────────────────────────
  toggleNiegaAlergias() {
    this.niegaAlergias = !this.niegaAlergias;
    if (this.niegaAlergias) {
      this.alergiasEditList = [];
    }
  }

  tieneAlergia(item: string): boolean {
    return this.alergiasEditList.includes(item);
  }

  toggleAlergia(item: string) {
    if (this.niegaAlergias) {
      this.niegaAlergias = false;
    }
    const idx = this.alergiasEditList.indexOf(item);
    if (idx >= 0) {
      this.alergiasEditList.splice(idx, 1);
    } else {
      this.alergiasEditList.push(item);
    }
  }

  agregarAlergiaPersonalizada() {
    if (this.nuevaAlergiaPersonalizada.trim()) {
      const val = this.nuevaAlergiaPersonalizada.trim();
      if (!this.alergiasEditList.includes(val)) {
        if (this.niegaAlergias) this.niegaAlergias = false;
        this.alergiasEditList.push(val);
      }
      this.nuevaAlergiaPersonalizada = '';
    }
  }

  removerAlergia(index: number) {
    this.alergiasEditList.splice(index, 1);
  }

  // ── 3. Fármacos Habituales & Posología ───────────────────────────
  alCambiarPrincipioActivo() {
    const principio = this.nuevoFarmaco.principioActivo;
    const encontrado = this.catalogoService.vademecum.find(f => f.principioActivo === principio);
    if (encontrado) {
      this.farmacoSeleccionadoCatalogo = encontrado;
      this.nuevoFarmaco.dosis = encontrado.dosisComunes[0] || '';
      this.nuevoFarmaco.frecuencia = encontrado.frecuenciasComunes[0] || '';
    } else {
      this.farmacoSeleccionadoCatalogo = null;
      this.nuevoFarmaco.dosis = '';
      this.nuevoFarmaco.frecuencia = '';
    }
  }

  agregarFarmaco() {
    if (!this.nuevoFarmaco.principioActivo.trim()) return;

    this.farmacosEditList.push({
      principioActivo: this.nuevoFarmaco.principioActivo.trim(),
      dosis: this.nuevoFarmaco.dosis.trim() || 'Dosis habitual',
      frecuencia: this.nuevoFarmaco.frecuencia.trim() || 'Cada 24 horas'
    });

    // Reset
    this.nuevoFarmaco = { principioActivo: '', dosis: '', frecuencia: '' };
    this.farmacoSeleccionadoCatalogo = null;
  }

  removerFarmaco(index: number) {
    this.farmacosEditList.splice(index, 1);
  }

  // ── 4. Anamnesis & Síntomas Guía ─────────────────────────────────
  tieneSintoma(sintoma: string): boolean {
    return this.sintomasGuiaEditList.includes(sintoma);
  }

  toggleSintoma(sintoma: string) {
    const idx = this.sintomasGuiaEditList.indexOf(sintoma);
    if (idx >= 0) {
      this.sintomasGuiaEditList.splice(idx, 1);
    } else {
      this.sintomasGuiaEditList.push(sintoma);
    }
  }

  // ── Guardado ─────────────────────────────────────────────────────
  guardarEdicion() {
    this.paciente.alergias = [...this.alergiasEditList];
    this.paciente.niegaAlergias = this.niegaAlergias;
    this.paciente.enfermedadesCronicas = [...this.enfermedadesEditList];
    this.paciente.farmacosHabituales = [...this.farmacosEditList];
    this.paciente.sintomasGuia = [...this.sintomasGuiaEditList];
    this.paciente.relatoAnamnesis = this.relatoAnamnesis;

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
