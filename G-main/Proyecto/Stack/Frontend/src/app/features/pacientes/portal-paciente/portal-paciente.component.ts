import { Component, OnInit, Input, OnChanges, SimpleChanges, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { PortalPacienteService, AtencionPaciente } from '../../../core/services/portal-paciente.service';
import { PacienteService } from '../../../core/services/paciente.service';

@Component({
  selector: 'app-portal-paciente',
  imports: [CommonModule, FormsModule],
  templateUrl: './portal-paciente.component.html',
  styleUrl: './portal-paciente.component.scss'
})
export class PortalPacienteComponent implements OnInit, OnChanges {
  @Input() rolActual: string = 'Paciente';

  perfil: any = null;
  atenciones: AtencionPaciente[] = [];
  cargando: boolean = true;
  descargandoPdfId: number | null = null;
  mensajeError: string = '';

  // Filtros Avanzados (UI/UX Pulido)
  busquedaTexto: string = '';
  filtroTipoDocumento: string = 'TODOS'; // 'TODOS' | 'CON_RECETA' | 'SOLO_EPICRISIS'
  filtroUrgencia: string = 'TODAS'; // 'TODAS' | 'ALTA' | 'MEDIA' | 'BAJA'
  filtroMedico: string = 'TODOS';

  // Rut seleccionado para auditoría clínica / demo
  rutPacienteDemo: string = '';
  listaPacientesDemo: any[] = [];

  constructor(
    private portalPacienteService: PortalPacienteService,
    private pacienteService: PacienteService,
    private cdr: ChangeDetectorRef
  ) {}

  ngOnInit(): void {
    this.resolverRutInicial();
    if (this.rolActual !== 'Paciente') {
      this.cargarListaDemostracion();
    }
    this.cargarDatosPortal();
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['rolActual']) {
      this.resolverRutInicial();
      if (this.rolActual !== 'Paciente') {
        this.cargarListaDemostracion();
      } else {
        this.listaPacientesDemo = [];
      }
      this.cargarDatosPortal();
    }
  }

  resolverRutInicial(): void {
    const rutGuardado = localStorage.getItem('usuario_rut');
    if (rutGuardado && rutGuardado.includes('-')) {
      this.rutPacienteDemo = rutGuardado;
    } else {
      this.rutPacienteDemo = '';
    }
  }

  cargarListaDemostracion(): void {
    if (this.rolActual === 'Paciente') {
      this.listaPacientesDemo = [];
      return;
    }

    this.pacienteService.listarPacientes().subscribe({
      next: (data) => {
        this.listaPacientesDemo = Array.isArray(data) ? data : [];
        if (this.listaPacientesDemo.length > 0 && !this.rutPacienteDemo) {
          this.rutPacienteDemo = this.listaPacientesDemo[0].rut;
          this.cargarDatosPortal();
        }
        this.cdr.markForCheck();
      },
      error: () => {}
    });
  }

  cargarDatosPortal(): void {
    this.cargando = true;
    this.mensajeError = '';
    this.cdr.markForCheck();

    // Si es Paciente, rutAUsar debe ser undefined para que el backend resuelva estrictamente desde el JWT autenticado
    const rutAUsar = this.rolActual === 'Paciente' ? undefined : (this.rutPacienteDemo || undefined);

    // Cargar perfil
    this.portalPacienteService.obtenerMiPerfil(rutAUsar).subscribe({
      next: (data) => {
        this.perfil = data;
        if (this.rolActual === 'Paciente' && data?.rut) {
          this.rutPacienteDemo = data.rut;
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        console.warn('No se pudo cargar perfil:', err);
      }
    });

    // Cargar atenciones
    this.portalPacienteService.obtenerMisAtenciones(rutAUsar).subscribe({
      next: (data) => {
        this.atenciones = Array.isArray(data) ? data : [];
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.cargando = false;
        this.mensajeError = 'No se pudieron recuperar las atenciones clínicas del paciente.';
        this.cdr.markForCheck();
      }
    });
  }

  cambiarPacienteDemo(): void {
    if (this.rolActual !== 'Paciente') {
      this.cargarDatosPortal();
    }
  }

  // ── Filtros y Búsqueda Avanzada ────────────────────────────────
  get medicosDisponibles(): string[] {
    const medicos = new Set<string>();
    this.atenciones.forEach(a => {
      if (a.medicoTratante && a.medicoTratante.trim().length > 0) {
        medicos.add(a.medicoTratante.trim());
      }
    });
    return Array.from(medicos);
  }

  tieneReceta(atencion: AtencionPaciente): boolean {
    if (!atencion) return false;
    const obs = (atencion.observaciones || '').toLowerCase();
    const diag = (atencion.diagnostico || '').toLowerCase();
    return obs.includes('prescripci') || obs.includes('fármaco') || obs.includes('comp') || obs.includes('mg') || obs.includes('puff');
  }

  get atencionesFiltradas(): AtencionPaciente[] {
    return this.atenciones.filter(a => {
      // 1. Filtro Tipo de Documento
      if (this.filtroTipoDocumento === 'CON_RECETA' && !this.tieneReceta(a)) {
        return false;
      }
      if (this.filtroTipoDocumento === 'SOLO_EPICRISIS' && this.tieneReceta(a)) {
        return false;
      }

      // 2. Filtro Urgencia
      if (this.filtroUrgencia !== 'TODAS' && (a.nivelUrgencia || '').toUpperCase() !== this.filtroUrgencia) {
        return false;
      }

      // 3. Filtro Médico
      if (this.filtroMedico !== 'TODOS' && a.medicoTratante !== this.filtroMedico) {
        return false;
      }

      // 4. Buscador por texto
      if (this.busquedaTexto.trim()) {
        const query = this.busquedaTexto.toLowerCase().trim();
        const enDiag = (a.diagnostico || '').toLowerCase().includes(query);
        const enMed = (a.medicoTratante || '').toLowerCase().includes(query);
        const enMot = (a.motivoConsulta || '').toLowerCase().includes(query);
        const enObs = (a.observaciones || '').toLowerCase().includes(query);
        const enEsp = (a.especialidad || '').toLowerCase().includes(query);
        if (!enDiag && !enMed && !enMot && !enObs && !enEsp) {
          return false;
        }
      }

      return true;
    });
  }

  get totalConReceta(): number {
    return this.atenciones.filter(a => this.tieneReceta(a)).length;
  }

  get totalSoloEpicrisis(): number {
    return this.atenciones.filter(a => !this.tieneReceta(a)).length;
  }

  limpiarFiltros(): void {
    this.busquedaTexto = '';
    this.filtroTipoDocumento = 'TODOS';
    this.filtroUrgencia = 'TODAS';
    this.filtroMedico = 'TODOS';
    this.cdr.markForCheck();
  }

  descargarPdf(idListaEspera: number): void {
    this.descargandoPdfId = idListaEspera;
    this.cdr.markForCheck();

    const rutAUsar = this.rolActual === 'Paciente' ? undefined : (this.rutPacienteDemo || undefined);
    const rutArchivo = this.perfil?.rut || this.rutPacienteDemo || 'paciente';

    this.portalPacienteService.descargarDocumentoPdf(idListaEspera, rutAUsar).subscribe({
      next: (blob) => {
        this.descargandoPdfId = null;
        const url = window.URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `comprobante_atencion_${rutArchivo}_${idListaEspera}.pdf`;
        document.body.appendChild(a);
        a.click();
        document.body.removeChild(a);
        window.URL.revokeObjectURL(url);
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.descargandoPdfId = null;
        alert('Error al descargar el documento oficial. Verifique que el servicio esté disponible.');
        this.cdr.markForCheck();
      }
    });
  }

  get iniciales(): string {
    if (!this.perfil?.nombre) return 'P';
    const partes = this.perfil.nombre.trim().split(' ');
    if (partes.length >= 2) {
      return (partes[0].charAt(0) + partes[1].charAt(0)).toUpperCase();
    }
    return partes[0].substring(0, 2).toUpperCase();
  }
}
