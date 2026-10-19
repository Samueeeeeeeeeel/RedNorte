import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface DispensacionReceta {
  idDispensacion: number;
  idListaEspera: number;
  rutPaciente: string;
  nombrePaciente: string;
  emailPaciente?: string;
  medicoTratante: string;
  diagnostico: string;
  farmacosDetalle: string;
  indicaciones?: string;
  estado: string; // 'PENDIENTE', 'ENTREGADO'
  fechaEmision: string;
  fechaEntrega?: string;
  despachadoPor?: string;
}

export interface MedicamentoInventario {
  idMedicamento: number;
  codigo: string;
  principioActivo: string;
  presentacion: string;
  concentracion: string;
  stockActual: number;
  stockMinimo: number;
  ubicacionBodega: string;
  ultimaActualizacion?: string;
}

@Injectable({
  providedIn: 'root'
})
export class FarmaciaService {
  private apiUrl = `${environment.apiUrl}/farmacia`;

  constructor(private http: HttpClient) {}

  private getAuthHeaders(): HttpHeaders {
    const token = localStorage.getItem('token_clinica') || '';
    return new HttpHeaders({
      'Authorization': `Bearer ${token}`
    });
  }

  listarRecetas(estado?: string): Observable<DispensacionReceta[]> {
    const params: any = {};
    if (estado) params.estado = estado;
    return this.http.get<DispensacionReceta[]>(`${this.apiUrl}/recetas`, {
      headers: this.getAuthHeaders(),
      params
    });
  }

  despacharReceta(id: number, despachadoPor?: string): Observable<DispensacionReceta> {
    return this.http.put<DispensacionReceta>(`${this.apiUrl}/recetas/${id}/entregar`, 
      { despachadoPor }, 
      { headers: this.getAuthHeaders() }
    );
  }

  listarInventario(): Observable<MedicamentoInventario[]> {
    return this.http.get<MedicamentoInventario[]>(`${this.apiUrl}/inventario`, {
      headers: this.getAuthHeaders()
    });
  }

  ajustarStock(id: number, stockActual: number): Observable<MedicamentoInventario> {
    return this.http.put<MedicamentoInventario>(`${this.apiUrl}/inventario/${id}/stock`, 
      { stockActual }, 
      { headers: this.getAuthHeaders() }
    );
  }

  descargarPdfReceta(idDispensacion: number): Observable<Blob> {
    return this.http.get(`${this.apiUrl}/recetas/${idDispensacion}/pdf`, {
      headers: this.getAuthHeaders(),
      responseType: 'blob'
    });
  }
}
