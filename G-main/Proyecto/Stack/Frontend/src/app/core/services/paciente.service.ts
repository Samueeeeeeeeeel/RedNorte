import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

@Injectable({
  providedIn: 'root'
})
export class PacienteService {
  private readonly baseUrl = environment.apiUrl;

  constructor(private http: HttpClient) {}

  listarPacientes(): Observable<any[]> {
    return this.http.get<any[]>(`${this.baseUrl}/pacientes`);
  }

  buscarPorRut(rut: string): Observable<any> {
    return this.http.get<any>(`${this.baseUrl}/pacientes/rut/${rut}`);
  }

  registrarPaciente(payload: any): Observable<any> {
    return this.http.post<any>(`${this.baseUrl}/auth/registro`, payload);
  }

  registrarPersonalAdmin(payload: any, rol: string): Observable<any> {
    return this.http.post<any>(`${this.baseUrl}/auth/admin/registro?rol=${rol}`, payload);
  }

  actualizarDatosClinicos(rut: string, payload: any): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/pacientes/rut/${rut}/clinicos`, payload);
  }

  rectificarIdentidad(rut: string, payload: { nuevoNombre: string; motivo: string }): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/pacientes/rut/${rut}/rectificar-identidad`, payload);
  }

  desactivarPaciente(rut: string): Observable<any> {
    return this.http.patch<any>(`${this.baseUrl}/pacientes/rut/${rut}/desactivar`, {});
  }

  activarPaciente(rut: string): Observable<any> {
    return this.http.patch<any>(`${this.baseUrl}/pacientes/rut/${rut}/activar`, {});
  }

  cambiarPassword(payload: { contrasenaActual: string; nuevaContrasena: string }): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/auth/cambiar-password`, payload);
  }

  listarUsuariosAdmin(rol?: string): Observable<any[]> {
    const url = rol ? `${this.baseUrl}/auth/admin/usuarios?rol=${rol}` : `${this.baseUrl}/auth/admin/usuarios`;
    return this.http.get<any[]>(url);
  }

  activarUsuarioAdmin(idUsuario: number): Observable<any> {
    return this.http.patch<any>(`${this.baseUrl}/auth/admin/usuarios/${idUsuario}/activar`, {});
  }

  desactivarUsuarioAdmin(idUsuario: number): Observable<any> {
    return this.http.patch<any>(`${this.baseUrl}/auth/admin/usuarios/${idUsuario}/desactivar`, {});
  }

  actualizarUsuarioAdmin(idUsuario: number, payload: any): Observable<any> {
    return this.http.put<any>(`${this.baseUrl}/auth/admin/usuarios/${idUsuario}`, payload);
  }

  obtenerHistorialAtenciones(rut: string): Observable<any[]> {
    return this.http.get<any[]>(`${this.baseUrl}/triage/paciente/rut/${rut}`);
  }

  obtenerMedicos(): Observable<any[]> {
    return this.http.get<any[]>(`${this.baseUrl}/auth/medicos`);
  }
}
