import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

@Component({
  selector: 'app-reportes-clinicos',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './reportes-clinicos.component.html',
  styleUrl: './reportes-clinicos.component.scss'
})
export class ReportesClinicosComponent {
  @Input() reportesData: any = {
    totalEnEspera: 0,
    totalEnAtencion: 0,
    totalAtendidos: 0,
    tiempoPromedioEsperaMinutos: 0,
    distribucionPorUrgencia: {},
    distribucionPorPrevision: {},
    distribucionPorSexo: {}
  };

  @Input() historialTriage: any[] = [];
  @Input() rolActual: string = 'Administrador';

  busquedaHistorial: string = '';
  filtroEstado: string = 'TODOS';

  objectKeys(obj: any): string[] {
    return obj ? Object.keys(obj) : [];
  }

  get totalUrgencias(): number {
    const d = this.reportesData?.distribucionPorUrgencia || {};
    return (d.ALTA || 0) + (d.MEDIA || 0) + (d.BAJA || 0);
  }

  getPorcentajeUrgencia(nivel: string): number {
    const total = this.totalUrgencias;
    if (!total || total === 0) return 0;
    const valor = this.reportesData?.distribucionPorUrgencia?.[nivel] || 0;
    return Math.round((valor / total) * 100);
  }

  get totalPrevisiones(): number {
    const d = this.reportesData?.distribucionPorPrevision || {};
    return Object.values(d).reduce((acc: number, val: any) => acc + (Number(val) || 0), 0);
  }

  getPorcentajePrevision(conteo: number): number {
    const total = this.totalPrevisiones;
    if (!total || total === 0) return 0;
    return Math.round((conteo / total) * 100);
  }

  get totalSexo(): number {
    const d = this.reportesData?.distribucionPorSexo || {};
    return Object.values(d).reduce((acc: number, val: any) => acc + (Number(val) || 0), 0);
  }

  getPorcentajeSexo(conteo: number): number {
    const total = this.totalSexo;
    if (!total || total === 0) return 0;
    return Math.round((conteo / total) * 100);
  }

  get historialFiltrado(): any[] {
    if (!this.historialTriage) return [];
    
    let lista = [...this.historialTriage];

    // Filtro por Estado
    if (this.filtroEstado !== 'TODOS') {
      lista = lista.filter(item => item.estado === this.filtroEstado);
    }

    // Filtro por Búsqueda
    if (this.busquedaHistorial.trim()) {
      const q = this.busquedaHistorial.toLowerCase().trim();
      lista = lista.filter(item => 
        (item.nombrePaciente && item.nombrePaciente.toLowerCase().includes(q)) ||
        (item.rutPaciente && item.rutPaciente.toLowerCase().includes(q)) ||
        (item.especialidad && item.especialidad.toLowerCase().includes(q)) ||
        (item.diagnostico && item.diagnostico.toLowerCase().includes(q)) ||
        (item.motivoConsulta && item.motivoConsulta.toLowerCase().includes(q))
      );
    }

    return lista;
  }
}
