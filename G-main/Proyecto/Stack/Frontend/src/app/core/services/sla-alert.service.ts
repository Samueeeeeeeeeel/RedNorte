import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface SlaCase {
  attentionId: string;
  patientId: string;
  patientName: string;
  category: string;
  waitingSince: string;
  threshold: string;
  status: 'WAITING_WITHIN_SLA' | 'SLA_EXCEEDED' | 'RESOLVED';
  lastUpdatedAt: string;
  lastProcessedOffset: number;
}

export interface SlaAlert {
  eventId: string;
  attentionId: string;
  patientId: string;
  patientName: string;
  category: string;
  type: 'ALERTA_SLA_GENERADA' | 'ALERTA_SLA_ACTUALIZADA' | 'ALERTA_SLA_RESUELTA';
  occurredAt: string;
  waitedFor: string;
  threshold: string;
  sourceEventOffset: number;
}

export interface SlaStatus {
  enabled: boolean;
  consumerName: string;
  activeCaseCount: number;
  recentAlertCount: number;
  activeCases: SlaCase[];
  recentAlerts: SlaAlert[];
  generatedAt: string;
}

@Injectable({ providedIn: 'root' })
export class SlaAlertService {
  constructor(private http: HttpClient) {}

  getStatus(): Observable<SlaStatus> {
    return this.http.get<SlaStatus>(
      `${environment.apiUrl}/streaming/sla/status`,
      { headers: this.getHeaders() }
    );
  }

  private getHeaders(): HttpHeaders {
    const token = typeof localStorage !== 'undefined'
      ? localStorage.getItem('token_clinica')
      : null;
    return new HttpHeaders({
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    });
  }
}
