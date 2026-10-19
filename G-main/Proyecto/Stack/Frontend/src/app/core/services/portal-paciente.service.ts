import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface AtencionPaciente {
  idListaEspera: number;
  idPaciente: number;
  rutPaciente: string;
  nombrePaciente: string;
  especialidad: string;
  nivelUrgencia: string;
  estado: string;
  motivoConsulta: string;
  diagnostico: string;
  observaciones: string;
  medicoTratante: string;
  fechaIngreso: string;
  fechaAtencion: string;
  fechaAlta: string;
}

@Injectable({
  providedIn: 'root'
})
export class PortalPacienteService {
  private apiUrl = `${environment.apiUrl}/portal-paciente`;

  constructor(private http: HttpClient) {}

  private getAuthHeaders(): HttpHeaders {
    const token = localStorage.getItem('token_clinica') || '';
    return new HttpHeaders({
      'Authorization': `Bearer ${token}`
    });
  }

  obtenerMisAtenciones(rut?: string): Observable<AtencionPaciente[]> {
    const params: any = {};
    if (rut) params.rutParam = rut;
    return this.http.get<AtencionPaciente[]>(`${this.apiUrl}/mis-atenciones`, {
      headers: this.getAuthHeaders(),
      params
    });
  }

  obtenerMiPerfil(rut?: string): Observable<any> {
    const params: any = {};
    if (rut) params.rutParam = rut;
    return this.http.get<any>(`${this.apiUrl}/mi-perfil`, {
      headers: this.getAuthHeaders(),
      params
    });
  }

  descargarDocumentoPdf(idListaEspera: number, rut?: string): Observable<Blob> {
    const params: any = {};
    if (rut) params.rutParam = rut;
    return this.http.get(`${this.apiUrl}/mis-documentos/${idListaEspera}/pdf`, {
      headers: this.getAuthHeaders(),
      params,
      responseType: 'blob'
    });
  }
}
