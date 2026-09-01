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

  obtenerReportes(): Observable<any> {
    return this.http.get<any>(`${this.baseUrl}/reportes`, this.getHttpOptions());
  }
}
