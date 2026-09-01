import { Component, OnInit, ChangeDetectorRef } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { HttpClient } from '@angular/common/http';
import { CommonModule } from '@angular/common';
import { environment } from '../../environments/environment';
import { auth } from '../firebase.config';
import { signInWithEmailAndPassword } from 'firebase/auth';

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

  // Mapeo de RUT a email para login con Firebase
  // Cuando el usuario ingresa su RUT, buscamos el email correspondiente
  private readonly RUT_A_EMAIL: { [key: string]: string } = {
    '12345678-9': 'admin@rednorte.cl',
    '98765432-1': 'medico@rednorte.cl',
    '15444333-2': 'roberto.silva@rednorte.cl',
    '14555666-7': 'maria.paz@rednorte.cl',
    '13777888-9': 'fernando.castro@rednorte.cl',
    '18765432-1': 'admision@rednorte.cl'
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
  async iniciarSesion() {
    this.mensajeError = '';
    this.cdr.detectChanges();
    
    const inputLimpio = this.emailOrRut ? this.emailOrRut.trim() : '';
    if (!inputLimpio || !this.password) {
      this.mensajeError = 'Por favor ingresa tu usuario/RUT y contraseña.';
      this.cdr.detectChanges();
      return;
    }

    this.cargando = true;
    this.cdr.detectChanges();

    // 1. Determinar el email: si el usuario escribió un RUT, lo mapeamos a email
    let emailParaFirebase = inputLimpio;
    if (!inputLimpio.includes('@')) {
      // Es un RUT — buscar el email correspondiente
      const emailMapeado = this.RUT_A_EMAIL[inputLimpio];
      if (emailMapeado) {
        emailParaFirebase = emailMapeado;
      } else {
        this.cargando = false;
        this.mensajeError = 'RUT no encontrado en el sistema.';
        this.cdr.detectChanges();
        return;
      }
    }

    try {
      // 2. Autenticar con Firebase Authentication
      const credencialFirebase = await signInWithEmailAndPassword(auth, emailParaFirebase, this.password);
      const firebaseUser = credencialFirebase.user;
      console.log('✅ Firebase Auth exitoso:', firebaseUser.email);

      // 3. Obtener el ID Token de Firebase
      const idToken = await firebaseUser.getIdToken();

      // 4. Enviar el token al backend para obtener roles y datos de la app
      //    Usamos la ruta relativa /api que Firebase Hosting proxea a Cloud Run
      this.http.post(`${environment.apiUrl}/auth/firebase-login`, { idToken, email: firebaseUser.email }).subscribe({
        next: (respuesta: any) => {
          this.cargando = false;
          console.log('✅ Backend validó el token:', respuesta);

          // 5. Auto-detección inteligente del portal según el rol del usuario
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

          // 6. Guardamos el TOKEN de Firebase y datos del usuario
          localStorage.setItem('token_clinica', idToken);
          if (respuesta.nombre) {
            localStorage.setItem('nombre_usuario', respuesta.nombre);
          }
          localStorage.setItem('portalSeleccionado', portalDestino);
          this.router.navigate(['/dashboard']);
          this.cdr.detectChanges();
        },
        error: (error) => {
          this.cargando = false;
          console.error('El backend rechazó el token:', error);
          this.mensajeError = 'Error al verificar credenciales con el servidor.';
          this.cdr.detectChanges();
        }
      });
    } catch (firebaseError: any) {
      this.cargando = false;
      console.error('Error Firebase Auth:', firebaseError);
      
      // Mensajes amigables según el tipo de error de Firebase
      switch (firebaseError.code) {
        case 'auth/user-not-found':
          this.mensajeError = 'Usuario no encontrado. Verifica tu email o RUT.';
          break;
        case 'auth/wrong-password':
        case 'auth/invalid-credential':
          this.mensajeError = 'Contraseña incorrecta. Intenta nuevamente.';
          break;
        case 'auth/too-many-requests':
          this.mensajeError = 'Demasiados intentos. Espera unos minutos e intenta de nuevo.';
          break;
        case 'auth/invalid-email':
          this.mensajeError = 'El formato del email no es válido.';
          break;
        default:
          this.mensajeError = 'Error de autenticación. Intenta nuevamente.';
      }
      this.cdr.detectChanges();
    }
  }
}
