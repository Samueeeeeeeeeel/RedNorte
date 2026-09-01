import { Component, OnInit, ChangeDetectorRef } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { CommonModule } from '@angular/common';
import { environment } from '../../environments/environment';

@Component({
  selector: 'app-login',
  imports: [FormsModule, CommonModule],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login implements OnInit {
  // Variables para guardar lo que el usuario escribe
  emailOrRut: string = '';
  password: string = '';

  // Variable para mostrar el título correcto
  portalSeleccionado: string = 'Administrador'; // por defecto

  // Variable para mostrar errores si pone mal la clave
  mensajeError: string = '';
  cargando: boolean = false;

  // Mapeo estricto de roles permitidos para cada portal
  private readonly ROLES_POR_PORTAL: { [key: string]: string[] } = {
    'Médico': ['ROLE_MEDICO', 'MEDICO', 'Médico'],
    'Admisión': ['ROLE_ADMISION', 'ADMISION', 'Admisión'],
    'Administrador': ['ROLE_ADMIN', 'ADMIN', 'Administrador']
  };

  portalesDisponibles = [
    { id: 'Médico', nombre: 'Médico', icono: '🩺', desc: 'Atención clínica', badge: 'Personal Médico' },
    { id: 'Admisión', nombre: 'Admisión', icono: '▤', desc: 'Recepción y triage', badge: 'Admisión y Triage' },
    { id: 'Administrador', nombre: 'Administrador', icono: '⚙', desc: 'Gestión del sistema', badge: 'Administración' }
  ];

  constructor(
    private router: Router,
    private http: HttpClient,
    private cdr: ChangeDetectorRef
  ) {}

  ngOnInit() {
    // Cuando la pantalla carga, leemos qué opción eligió en el Home
    const guardado = localStorage.getItem('portalSeleccionado');
    if (guardado && this.portalesDisponibles.some(p => p.id === guardado)) {
      this.portalSeleccionado = guardado;
    }
  }

  seleccionarPortal(portal: string) {
    this.portalSeleccionado = portal;
    localStorage.setItem('portalSeleccionado', portal);
    this.mensajeError = '';
    this.cdr.detectChanges();
  }

  get portalActualInfo() {
    return this.portalesDisponibles.find(p => p.id === this.portalSeleccionado) || this.portalesDisponibles[0];
  }

  volverAlHome() {
    this.router.navigate(['/']);
  }

  // Función que se ejecuta al hacer clic en el botón
  iniciarSesion() {
    this.mensajeError = '';
    this.cdr.detectChanges();
    
    const inputLimpio = this.emailOrRut ? this.emailOrRut.trim() : '';
    if (!inputLimpio || !this.password) {
      this.mensajeError = 'Por favor ingresa tu usuario/RUT y contraseña.';
      this.cdr.detectChanges();
      return;
    }

    this.cargando = true;

    // 1. Armamos el paquete de datos para Spring Boot
    const body = {
      email: inputLimpio.includes('@') ? inputLimpio : null,
      rut: !inputLimpio.includes('@') ? inputLimpio : null,
      contrasena: this.password
    };

    // 2. Disparamos la petición real al Backend
    this.http.post(`${environment.apiUrl}/auth/login`, body).subscribe({
      next: (respuesta: any) => {
        this.cargando = false;
        console.log('¡Conectado exitosamente!', respuesta);
        
        // 3. Auto-detección inteligente del portal según el rol del usuario:
        const rolesUsuario: string[] = respuesta.roles || [];
        let portalDestino = this.portalSeleccionado;
        const rolesPermitidos = this.ROLES_POR_PORTAL[this.portalSeleccionado] || [];
        const tieneAcceso = rolesUsuario.some(r => rolesPermitidos.includes(r));

        if (!tieneAcceso) {
          if (rolesUsuario.some(r => ['ROLE_ADMIN', 'ADMIN', 'Administrador'].includes(r))) {
            portalDestino = 'Administrador';
          } else if (rolesUsuario.some(r => ['ROLE_MEDICO', 'MEDICO', 'Médico'].includes(r))) {
            portalDestino = 'Médico';
          } else if (rolesUsuario.some(r => ['ROLE_ADMISION', 'ADMISION', 'Admisión'].includes(r))) {
            portalDestino = 'Admisión';
          }
        }

        // 4. Guardamos el TOKEN real de seguridad y datos verificados
        localStorage.setItem('token_clinica', respuesta.token);
        if (respuesta.nombre) {
          localStorage.setItem('nombre_usuario', respuesta.nombre);
        }
        localStorage.setItem('portalSeleccionado', portalDestino);
        this.router.navigate(['/dashboard']);
      },
      error: (error) => {
        this.cargando = false;
        console.error('El backend rechazó el acceso:', error);
        this.mensajeError = 'Credenciales incorrectas. Revisa tu usuario y contraseña.';
        this.cdr.detectChanges();
      }
    });
  }
}
