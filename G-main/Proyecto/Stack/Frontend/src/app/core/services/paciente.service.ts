import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';

@Injectable({
  providedIn: 'root'
})
export class PacienteService {
  private readonly baseUrl = 'http://localhost:8080/api';

  constructor(private http: HttpClient) {}

  private getHttpOptions() {
    const token = localStorage.getItem('token_clinica');
    return {
      headers: new HttpHeaders({
        'Authorization': `Bearer ${token}`
      })
    };
  }

  listarPacientes(): Observable<any[]> {
    return this.http.get<any[]>(`${this.baseUrl}/pacientes`, this.getHttpOptions());
  }

  buscarPorRut(rut: string): Observable<any> {
    return this.http.get<any>(`${this.baseUrl}/pacientes/rut/${rut}`, this.getHttpOptions());
  }

  registrarPaciente(payload: any): Observable<any> {
    return this.http.post<any>(`${this.baseUrl}/auth/registro`, payload, this.getHttpOptions());
  }

  registrarPersonalAdmin(payload: any, rol: string): Observable<any> {
    return this.http.post<any>(`${this.baseUrl}/auth/admin/registro?rol=${rol}`, payload, this.getHttpOptions());
  }

  actualizarDatosClinicos(rut: string, payload: any): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/pacientes/rut/${rut}/clinicos`, payload, this.getHttpOptions());
  }

  desactivarPaciente(rut: string): Observable<any> {
    return this.http.patch<any>(`${this.baseUrl}/pacientes/rut/${rut}/desactivar`, {}, this.getHttpOptions());
  }

  activarPaciente(rut: string): Observable<any> {
    return this.http.patch<any>(`${this.baseUrl}/pacientes/rut/${rut}/activar`, {}, this.getHttpOptions());
  }

  cambiarPassword(payload: { contrasenaActual: string; nuevaContrasena: string }): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/auth/cambiar-password`, payload, this.getHttpOptions());
  }
}
