import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface AuditoriaEvento {
  idAuditoria: number;
  modulo: string;
  accion: string;
  rutAfectado: string;
  usuarioResponsable: string;
  detalle: string;
  fechaRegistro: string;
}

@Injectable({
  providedIn: 'root'
})
export class AuditoriaService {
  private apiUrl = `${environment.apiUrl}/admin/auditoria`;

  constructor(private http: HttpClient) {}

  private getAuthHeaders(): HttpHeaders {
    const token = localStorage.getItem('token_clinica') || '';
    return new HttpHeaders({
      'Authorization': `Bearer ${token}`
    });
  }

  listarUltimosEventos(modulo?: string): Observable<AuditoriaEvento[]> {
    const params: any = {};
    if (modulo) params.modulo = modulo;
    return this.http.get<AuditoriaEvento[]>(this.apiUrl, {
      headers: this.getAuthHeaders(),
      params
    });
  }
}
