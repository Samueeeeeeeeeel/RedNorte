import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit } from '@angular/core';
import { Subscription, catchError, of, switchMap, timer } from 'rxjs';
import {
  SlaAlert,
  SlaAlertService,
  SlaCase,
  SlaStatus
} from '../../core/services/sla-alert.service';

@Component({
  selector: 'app-sla-alertas',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './sla-alertas.component.html',
  styleUrl: './sla-alertas.component.scss'
})
export class SlaAlertasComponent implements OnInit, OnDestroy {
  status: SlaStatus | null = null;
  loading = true;
  error = '';
  private refreshSubscription?: Subscription;

  constructor(private slaService: SlaAlertService) {}

  ngOnInit(): void {
    this.refreshSubscription = timer(0, 5000)
      .pipe(
        switchMap(() => this.slaService.getStatus().pipe(
          catchError(() => {
            this.error = 'No fue posible consultar el consumidor SLA.';
            this.loading = false;
            return of(null);
          })
        ))
      )
      .subscribe(status => {
        if (status) {
          this.status = status;
          this.error = '';
          this.loading = false;
        }
      });
  }

  ngOnDestroy(): void {
    this.refreshSubscription?.unsubscribe();
  }

  refreshNow(): void {
    this.loading = true;
    this.slaService.getStatus().subscribe({
      next: status => {
        this.status = status;
        this.error = '';
        this.loading = false;
      },
      error: () => {
        this.error = 'No fue posible consultar el consumidor SLA.';
        this.loading = false;
      }
    });
  }

  categoryClass(category: string): string {
    return `category-${(category || 'C3').toLowerCase()}`;
  }

  alertLabel(alert: SlaAlert): string {
    switch (alert.type) {
      case 'ALERTA_SLA_GENERADA': return 'SLA excedido';
      case 'ALERTA_SLA_ACTUALIZADA': return 'SLA actualizado';
      case 'ALERTA_SLA_RESUELTA': return 'Caso resuelto';
      default: return alert.type;
    }
  }

  alertClass(alert: SlaAlert): string {
    return alert.type === 'ALERTA_SLA_RESUELTA' ? 'resolved' : 'breached';
  }

  minutesFromDuration(value: string): number {
    if (!value) return 0;
    const match = value.match(/^PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?$/);
    if (!match) return 0;
    return Math.round(
      Number(match[1] || 0) * 60 +
      Number(match[2] || 0) +
      Number(match[3] || 0) / 60
    );
  }

  trackCase(_: number, item: SlaCase): string {
    return item.attentionId;
  }

  trackAlert(_: number, item: SlaAlert): string {
    return item.eventId;
  }
}
