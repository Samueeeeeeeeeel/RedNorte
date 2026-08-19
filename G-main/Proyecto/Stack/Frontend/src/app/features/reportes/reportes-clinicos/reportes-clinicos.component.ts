import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';

@Component({
  selector: 'app-reportes-clinicos',
  imports: [CommonModule],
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
    distribucionPorPrevision: {}
  };

  @Input() historialTriage: any[] = [];
  @Input() rolActual: string = 'Administrador';

  objectKeys(obj: any): string[] {
    return obj ? Object.keys(obj) : [];
  }
}
