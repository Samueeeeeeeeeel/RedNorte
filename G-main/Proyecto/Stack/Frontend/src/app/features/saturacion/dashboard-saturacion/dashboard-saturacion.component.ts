import { Component, Input, Output, EventEmitter, OnInit, OnDestroy, ChangeDetectorRef, HostListener } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Subscription } from 'rxjs';
import { StreamingHospitalService } from '../../../core/services/streaming-hospital.service';

@Component({
  selector: 'app-dashboard-saturacion',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './dashboard-saturacion.component.html',
  styleUrl: './dashboard-saturacion.component.scss'
})
export class DashboardSaturacionComponent implements OnInit, OnDestroy {
  @Input() rolActual: string = 'Administrador';
  @Input() modoKiosk: boolean = false;
  @Output() onToggleKiosk = new EventEmitter<boolean>();

  wsConectado: boolean = false;
  simulando: boolean = false;
  metricas: any = null;

  // Telemetría dinámica para Modo TV Urgencias
  horaActualStr: string = '';
  segundosDesdeUltimoPulso: number = 0;
  private ultimoPulsoMs: number = Date.now();
  private relojInterval: any = null;

  private subs: Subscription[] = [];

  constructor(
    private streamingService: StreamingHospitalService,
    private cdr: ChangeDetectorRef
  ) {}

  ngOnInit(): void {
    this.actualizarRelojEnVivo();
    this.relojInterval = setInterval(() => {
      this.actualizarRelojEnVivo();
      this.cdr.detectChanges();
    }, 1000);

    this.subs.push(
      this.streamingService.conexionActiva$.subscribe(activo => {
        this.wsConectado = activo;
        this.cdr.detectChanges();
      }),
      this.streamingService.metricasSaturacion$.subscribe(snapshot => {
        if (snapshot) {
          this.metricas = snapshot;
          this.ultimoPulsoMs = Date.now();
          this.segundosDesdeUltimoPulso = 0;
          this.cdr.detectChanges();
        }
      })
    );

    // Cargar snapshot inicial en memoria
    this.cargarSnapshotInicial();
  }

  ngOnDestroy(): void {
    this.subs.forEach(s => s.unsubscribe());
    if (this.relojInterval) {
      clearInterval(this.relojInterval);
      this.relojInterval = null;
    }
  }

  @HostListener('document:keydown.escape')
  onEscapeKey(): void {
    if (this.modoKiosk) {
      this.modoKiosk = false;
      this.onToggleKiosk.emit(false);
      this.cdr.detectChanges();
    }
  }

  @HostListener('document:fullscreenchange')
  onFullscreenChange(): void {
    if (typeof document !== 'undefined' && !document.fullscreenElement && this.modoKiosk) {
      this.modoKiosk = false;
      this.onToggleKiosk.emit(false);
      this.cdr.detectChanges();
    }
  }

  private actualizarRelojEnVivo(): void {
    const ahora = new Date();
    this.horaActualStr = ahora.toLocaleTimeString('es-CL', {
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hour12: false
    });
    this.segundosDesdeUltimoPulso = Math.max(0, Math.floor((Date.now() - this.ultimoPulsoMs) / 1000));
  }

  cargarSnapshotInicial(): void {
    this.streamingService.obtenerSnapshotSaturacion().subscribe({
      next: (snap) => {
        if (snap) {
          this.metricas = snap;
          this.ultimoPulsoMs = Date.now();
          this.segundosDesdeUltimoPulso = 0;
          this.cdr.detectChanges();
        }
      },
      error: () => {}
    });
  }

  toggleModoKioskTv(): void {
    this.modoKiosk = !this.modoKiosk;
    this.onToggleKiosk.emit(this.modoKiosk);

    if (typeof document !== 'undefined') {
      try {
        if (this.modoKiosk && !document.fullscreenElement && document.documentElement.requestFullscreen) {
          document.documentElement.requestFullscreen().catch(() => {});
        } else if (!this.modoKiosk && document.fullscreenElement && document.exitFullscreen) {
          document.exitFullscreen().catch(() => {});
        }
      } catch {}
    }
  }

  liberarBoxIndividual(box: any): void {
    if (this.simulando || !box?.ocupado) return;
    this.simulando = true;
    this.streamingService.liberarBoxEspecifico(box).subscribe({
      next: (snap) => {
        this.simulando = false;
        if (snap) {
          this.metricas = snap;
          this.ultimoPulsoMs = Date.now();
        }
        this.cdr.detectChanges();
      },
      error: () => {
        this.simulando = false;
        this.cdr.detectChanges();
      }
    });
  }

  calcularPorcentajeSla(categoria: 'C1' | 'C2' | 'C3' | 'C4'): number {
    const tiempos = this.metricas?.tiemposPromedioEsperaMinutos || {};
    const valor = Number(tiempos[categoria] ?? 0);
    const metas: Record<string, number> = { C1: 5, C2: 30, C3: 90, C4: 180 };
    const meta = metas[categoria] || 60;
    if (valor <= 0) return 8;
    return Math.min(100, Math.max(8, Math.round((valor / meta) * 100)));
  }

  obtenerMinutosEnBox(horaOcupacion?: string | null): string {
    if (!horaOcupacion) return 'Recién ingresado';
    const inicio = new Date(horaOcupacion).getTime();
    if (isNaN(inicio)) return 'En atención';
    const diffMin = Math.max(0, Math.floor((Date.now() - inicio) / 60000));
    if (diffMin < 1) return '< 1 min en box';
    return `${diffMin} min en box`;
  }

  obtenerIconoTipoBox(tipo?: string): string {
    switch ((tipo || '').toUpperCase()) {
      case 'TRIAGE_ENFERMERIA': return '💉';
      case 'REANIMACION': return '🚨';
      case 'URGENCIA_ADULTO': return '🩺';
      case 'URGENCIA_INFANTIL': return '👶';
      case 'PROCEDIMIENTOS': return '🩹';
      case 'CONSULTA_RAPIDA': return '📋';
      default: return '🏢';
    }
  }

  obtenerEtiquetaTipoBox(box: any): string {
    if (box?.nombreTipo) return box.nombreTipo;
    switch ((box?.tipo || '').toUpperCase()) {
      case 'TRIAGE_ENFERMERIA': return 'Box Evaluación Enfermería';
      case 'REANIMACION': return 'Box de Reanimación (Shock Room)';
      case 'URGENCIA_ADULTO': return 'Box Urgencia Adulto';
      case 'URGENCIA_INFANTIL': return 'Box Urgencia Infantil';
      case 'PROCEDIMIENTOS': return 'Box de Procedimientos / Curaciones';
      case 'CONSULTA_RAPIDA': return 'Box Consulta Rápida';
      default: return 'Box General';
    }
  }

  get estadoSemaforoClase(): string {
    const ind = this.metricas?.indiceSaturacion || 'NORMAL_VERDE';
    if (ind.includes('ROJO')) return 'critico';
    if (ind.includes('AMARILLO')) return 'alerta';
    return 'normal';
  }

  get etiquetaSemaforo(): string {
    const ind = this.metricas?.indiceSaturacion || 'NORMAL_VERDE';
    if (ind.includes('ROJO')) return 'SATURACIÓN CRÍTICA — CÓDIGO ROJO';
    if (ind.includes('AMARILLO')) return 'ALERTA PREVENTIVA DE CAPACIDAD';
    return 'OPERACIÓN NORMAL — FLUJO ESTABLE';
  }
}
