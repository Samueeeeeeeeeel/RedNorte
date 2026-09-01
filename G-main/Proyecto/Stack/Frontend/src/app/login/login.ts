import { Component, ChangeDetectorRef } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { CommonModule } from '@angular/common';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../environments/environment';
import { auth } from '../firebase.config';
import { signInWithEmailAndPassword } from 'firebase/auth';

@Component({
  selector: 'app-login',
  imports: [FormsModule, CommonModule],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login {
  // Variables del formulario
  emailOrRut: string = '';
  password: string = '';

  // Variables de estado
  mensajeError: string = '';
  cargando: boolean = false;

  // Mapeo inicial de respaldo de RUT a email institucional
  private readonly RUT_A_EMAIL: { [key: string]: string } = {
    '12345678-9': 'admin@rednorte.cl',
    '98765432-1': 'medico@rednorte.cl',
    '15444333-2': 'roberto.silva@rednorte.cl',
    '14555666-7': 'maria.paz@rednorte.cl',
    '13777888-9': 'fernando.castro@rednorte.cl',
    '18765432-1': 'admision@rednorte.cl',
    '11111111-1': 'paciente@rednorte.cl',
    '22222222-2': 'paciente2@rednorte.cl'
  };

  constructor(
    private router: Router,
    private http: HttpClient,
    private cdr: ChangeDetectorRef
  ) {}

  volverAlHome() {
    this.router.navigate(['/']);
  }

  // Función principal de inicio de sesión unificado con Firebase Auth
  async iniciarSesion() {
    this.mensajeError = '';
    this.cdr.detectChanges();
    
    const inputLimpio = this.emailOrRut ? this.emailOrRut.trim() : '';
    if (!inputLimpio || !this.password) {
      this.mensajeError = 'Por favor ingresa tu correo/RUT y contraseña.';
      this.cdr.detectChanges();
      return;
    }

    this.cargando = true;
    this.cdr.detectChanges();

    // 1. Resolver identificador: si es un RUT, lo resolvemos a su correo institucional
    let emailParaFirebase = inputLimpio;
    if (!inputLimpio.includes('@')) {
      // Primero revisamos el mapa rápido en memoria
      if (this.RUT_A_EMAIL[inputLimpio]) {
        emailParaFirebase = this.RUT_A_EMAIL[inputLimpio];
      } else {
        // Consultamos dinámicamente al backend para resolver el RUT de usuarios creados
        try {
          const resp = await firstValueFrom(
            this.http.get<{ email: string }>(`${environment.apiUrl}/auth/resolver-rut/${encodeURIComponent(inputLimpio)}`)
          );
          if (resp && resp.email) {
            emailParaFirebase = resp.email;
          } else {
            throw new Error('RUT no encontrado');
          }
        } catch (rutErr) {
          this.cargando = false;
          this.mensajeError = 'RUT no encontrado en el sistema o cuenta inactiva.';
          this.cdr.detectChanges();
          return;
        }
      }
    }

    try {
      // 2. Autenticación con Firebase Authentication SDK
      const credencialFirebase = await signInWithEmailAndPassword(auth, emailParaFirebase, this.password);
      const firebaseUser = credencialFirebase.user;
      console.log('✅ Firebase Auth exitoso:', firebaseUser.email);

      // 3. Obtener el ID Token de Firebase
      const idToken = await firebaseUser.getIdToken();

      // 4. Validar token con el backend Spring Boot para sincronizar roles de base de datos
      this.http.post(`${environment.apiUrl}/auth/firebase-login`, { idToken, email: firebaseUser.email }).subscribe({
        next: (respuesta: any) => {
          this.cargando = false;
          console.log('✅ Backend validó el token:', respuesta);

          // 5. Detección automática del rol del usuario
          const rolesUsuario: string[] = respuesta.roles || [];
          let portalDestino = 'Médico'; // Por defecto

          if (rolesUsuario.some(r => ['ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR'].includes(r))) {
            portalDestino = 'Administrador';
          } else if (rolesUsuario.some(r => ['ROLE_ADMISION', 'ADMISION', 'Admisión', 'ROLE_RECEPCION'].includes(r))) {
            portalDestino = 'Admisión';
          } else if (rolesUsuario.some(r => ['ROLE_MEDICO', 'MEDICO', 'Médico', 'ROLE_DOCTOR'].includes(r))) {
            portalDestino = 'Médico';
          }

          // 6. Almacenar sesión y credenciales necesarias para peticiones subsecuentes
          const tokenFinal = respuesta.token || idToken;
          localStorage.setItem('token_clinica', tokenFinal);
          localStorage.setItem('portalSeleccionado', portalDestino);

          if (respuesta.nombre) {
            localStorage.setItem('nombre_usuario', respuesta.nombre);
          }

          // 7. Redirigir al Dashboard clínico
          this.router.navigate(['/dashboard']);
          this.cdr.detectChanges();
        },
        error: (error) => {
          this.cargando = false;
          console.error('El backend rechazó el token:', error);
          this.mensajeError = error.error?.mensaje || 'Error al sincronizar credenciales con el servidor.';
          this.cdr.detectChanges();
        }
      });
    } catch (firebaseError: any) {
      this.cargando = false;
      console.error('Error Firebase Auth:', firebaseError);
      
      // Mensajes amigables según el código de error de Firebase
      switch (firebaseError.code) {
        case 'auth/user-not-found':
          this.mensajeError = 'Usuario no registrado en Firebase. Verifica tu correo o RUT.';
          break;
        case 'auth/wrong-password':
        case 'auth/invalid-credential':
          this.mensajeError = 'Contraseña incorrecta. Intenta nuevamente.';
          break;
        case 'auth/too-many-requests':
          this.mensajeError = 'Demasiados intentos fallidos. Espera unos minutos e intenta de nuevo.';
          break;
        case 'auth/invalid-email':
          this.mensajeError = 'El formato del correo no es válido.';
          break;
        default:
          this.mensajeError = 'Error de autenticación. Verifica tus datos e intenta nuevamente.';
      }
      this.cdr.detectChanges();
    }
  }
}
