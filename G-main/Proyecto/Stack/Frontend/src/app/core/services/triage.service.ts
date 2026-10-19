import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

@Injectable({
  providedIn: 'root'
})
export class TriageService {
  private readonly baseUrl = `${environment.apiUrl}/triage`;

  constructor(private http: HttpClient) {}

  private getHttpOptions() {
    const token = localStorage.getItem('token_clinica');
    return {
      headers: new HttpHeaders({
        'Authorization': `Bearer ${token}`
      })
    };
  }

  obtenerActivos(): Observable<any[]> {
    return this.http.get<any[]>(`${this.baseUrl}/activos`, this.getHttpOptions());
  }

  obtenerTodos(): Observable<any[]> {
    return this.http.get<any[]>(`${this.baseUrl}/todos`, this.getHttpOptions());
  }

  ingresarTriage(payload: any): Observable<any> {
    return this.http.post<any>(`${this.baseUrl}/ingreso`, payload, this.getHttpOptions());
  }

  iniciarAtencion(idListaEspera: number, payload?: any): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/${idListaEspera}/atender`, payload || {}, this.getHttpOptions());
  }

  darAlta(idListaEspera: number, payload: any): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/${idListaEspera}/alta`, payload, this.getHttpOptions());
  }

  reasignarAtencion(idListaEspera: number, payload: any): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/${idListaEspera}/reasignar`, payload, this.getHttpOptions());
  }

  obtenerReportes(): Observable<any> {
    return this.http.get<any>(`${this.baseUrl}/reportes`, this.getHttpOptions());
  }

  // Lista exclusiva para la enfermera: pacientes PENDIENTE ingresados por Admisión
  obtenerPendientesEnfermera(): Observable<any[]> {
    return this.http.get<any[]>(`${this.baseUrl}/enfermera/pendientes`, this.getHttpOptions());
  }

  // Lista exclusiva para el médico: pacientes EN_EVALUACION + EN_ATENCION derivados por enfermera
  obtenerListaEsperaMedico(): Observable<any[]> {
    return this.http.get<any[]>(`${this.baseUrl}/medico/lista-espera`, this.getHttpOptions());
  }

  // Enfermera clasifica la urgencia y deriva el paciente al médico
  clasificarTriage(idListaEspera: number, payload: { nivelUrgencia: string; medicoTratante?: string; observaciones?: string }): Observable<any> {
    return this.http.patch<any>(`${this.baseUrl}/${idListaEspera}/clasificar`, payload, this.getHttpOptions());
  }
}
