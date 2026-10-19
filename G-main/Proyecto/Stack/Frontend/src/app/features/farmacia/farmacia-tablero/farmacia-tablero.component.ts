import { Component, OnInit, ChangeDetectorRef, Input } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { FarmaciaService, DispensacionReceta, MedicamentoInventario } from '../../../core/services/farmacia.service';
import { RealtimeSyncService } from '../../../core/services/realtime-sync.service';

@Component({
  selector: 'app-farmacia-tablero',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './farmacia-tablero.component.html',
  styleUrl: './farmacia-tablero.component.scss'
})
export class FarmaciaTableroComponent implements OnInit {
  @Input() rolActual: string = '';

  tabActivo: 'picking' | 'bodega' = 'picking';

  get puedeDespachar(): boolean {
    return this.rolActual === 'Farmacia' || this.rolActual === 'Administrador';
  }

  recetas: DispensacionReceta[] = [];
  inventario: MedicamentoInventario[] = [];

  filtroEstadoRecetas: string = 'TODAS';
  busquedaRecetas: string = '';
  busquedaStock: string = '';

  cargando: boolean = false;
  mensajeExito: string = '';
  mensajeError: string = '';

  // Edición de Stock Rápido
  medicamentoEditando: MedicamentoInventario | null = null;
  nuevoStockValor: number = 0;

  constructor(
    private farmaciaService: FarmaciaService,
    private realtimeSyncService: RealtimeSyncService,
    private cdr: ChangeDetectorRef
  ) {}

  ngOnInit(): void {
    this.cargarDatos();

    // Sincronización en tiempo real ante altas médicas y despachos
    this.realtimeSyncService.triageUpdates$.subscribe(() => {
      this.cargarDatos();
    });
  }

  cargarDatos(): void {
    this.cargando = true;
    this.farmaciaService.listarRecetas().subscribe({
      next: (recetas: DispensacionReceta[]) => {
        this.recetas = recetas;
        this.cargando = false;
        this.cdr.detectChanges();
      },
      error: () => {
        this.cargando = false;
        this.cdr.detectChanges();
      }
    });

    this.farmaciaService.listarInventario().subscribe({
      next: (inv: MedicamentoInventario[]) => {
        this.inventario = inv;
        this.cdr.detectChanges();
      },
      error: () => {
        this.cdr.detectChanges();
      }
    });
  }

  get recetasFiltradas(): DispensacionReceta[] {
    return this.recetas.filter(r => {
      const cumpleEstado = this.filtroEstadoRecetas === 'TODAS' || r.estado === this.filtroEstadoRecetas;
      const b = this.busquedaRecetas.toLowerCase().trim();
      const cumpleBusqueda = !b || 
        r.nombrePaciente.toLowerCase().includes(b) ||
        r.rutPaciente.toLowerCase().includes(b) ||
        r.medicoTratante.toLowerCase().includes(b) ||
        r.diagnostico.toLowerCase().includes(b);
      return cumpleEstado && cumpleBusqueda;
    });
  }

  get totalPendientes(): number {
    return this.recetas.filter(r => r.estado === 'PENDIENTE').length;
  }

  get totalEntregadas(): number {
    return this.recetas.filter(r => r.estado === 'ENTREGADO').length;
  }

  get inventarioFiltrado(): MedicamentoInventario[] {
    return this.inventario.filter(m => {
      const b = this.busquedaStock.toLowerCase().trim();
      return !b || 
        m.principioActivo.toLowerCase().includes(b) ||
        m.codigo.toLowerCase().includes(b) ||
        m.ubicacionBodega?.toLowerCase().includes(b);
    });
  }

  despacharReceta(receta: DispensacionReceta): void {
    const nombreUsuario = localStorage.getItem('nombre_usuario') || 'Químico Farmacéutico';
    this.farmaciaService.despacharReceta(receta.idDispensacion, nombreUsuario).subscribe({
      next: () => {
        this.mostrarExito(`Receta para ${receta.nombrePaciente} despachada y entregada con éxito.`);
        this.cargarDatos();
      },
      error: (err: any) => {
        this.mostrarError(err.error?.mensaje || 'Error al despachar receta.');
      }
    });
  }

  descargarPdf(idDispensacion: number, rut: string): void {
    this.farmaciaService.descargarPdfReceta(idDispensacion).subscribe({
      next: (blob: Blob) => {
        const url = window.URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `receta_${rut}_folio_${idDispensacion}.pdf`;
        document.body.appendChild(a);
        a.click();
        document.body.removeChild(a);
        window.URL.revokeObjectURL(url);
      },
      error: () => {
        this.mostrarError('Error al descargar el PDF de la receta.');
      }
    });
  }

  parseFarmacos(farmacosJson: string): any[] {
    try {
      return JSON.parse(farmacosJson);
    } catch {
      return [{ principioActivo: farmacosJson, dosis: '1 unidad', frecuencia: 'Indicación médica' }];
    }
  }

  abrirAjusteStock(med: MedicamentoInventario): void {
    this.medicamentoEditando = med;
    this.nuevoStockValor = med.stockActual;
  }

  guardarAjusteStock(): void {
    if (!this.medicamentoEditando) return;
    this.farmaciaService.ajustarStock(this.medicamentoEditando.idMedicamento, this.nuevoStockValor).subscribe({
      next: () => {
        this.mostrarExito(`Stock actualizado para ${this.medicamentoEditando?.principioActivo}`);
        this.medicamentoEditando = null;
        this.cargarDatos();
      },
      error: () => {
        this.mostrarError('Error al actualizar el stock.');
      }
    });
  }

  private mostrarExito(msg: string) {
    this.mensajeExito = msg;
    this.cdr.detectChanges();
    setTimeout(() => { this.mensajeExito = ''; this.cdr.detectChanges(); }, 4000);
  }

  private mostrarError(msg: string) {
    this.mensajeError = msg;
    this.cdr.detectChanges();
    setTimeout(() => { this.mensajeError = ''; this.cdr.detectChanges(); }, 4000);
  }
}
