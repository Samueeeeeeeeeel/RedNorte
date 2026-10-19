import { Component, OnInit, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuditoriaService, AuditoriaEvento } from '../../../core/services/auditoria.service';
import { RealtimeSyncService } from '../../../core/services/realtime-sync.service';

@Component({
  selector: 'app-auditoria-visor',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './auditoria-visor.component.html',
  styleUrl: './auditoria-visor.component.scss'
})
export class AuditoriaVisorComponent implements OnInit {
  eventos: AuditoriaEvento[] = [];
  cargando: boolean = false;
  filtroModulo: string = 'TODOS';
  busqueda: string = '';

  constructor(
    private auditoriaService: AuditoriaService,
    private realtimeSyncService: RealtimeSyncService,
    private cdr: ChangeDetectorRef
  ) {}

  ngOnInit(): void {
    this.cargarAuditoria();

    // Actualización automática al recibir eventos
    this.realtimeSyncService.triageUpdates$.subscribe(() => {
      this.cargarAuditoria();
    });
  }

  cargarAuditoria(): void {
    this.cargando = true;
    this.auditoriaService.listarUltimosEventos().subscribe({
      next: (data: AuditoriaEvento[]) => {
        this.eventos = data;
        this.cargando = false;
        this.cdr.detectChanges();
      },
      error: () => {
        this.cargando = false;
        this.cdr.detectChanges();
      }
    });
  }

  get eventosFiltrados(): AuditoriaEvento[] {
    return this.eventos.filter(e => {
      const cumpleModulo = this.filtroModulo === 'TODOS' || e.modulo === this.filtroModulo;
      const b = this.busqueda.toLowerCase().trim();
      const cumpleBusqueda = !b || 
        e.accion?.toLowerCase().includes(b) ||
        e.rutAfectado?.toLowerCase().includes(b) ||
        e.usuarioResponsable?.toLowerCase().includes(b) ||
        e.detalle?.toLowerCase().includes(b);
      return cumpleModulo && cumpleBusqueda;
    });
  }
}
