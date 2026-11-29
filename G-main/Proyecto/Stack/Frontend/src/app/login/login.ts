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
  // ── Variables del formulario Paso 1 (correo/RUT + contraseña) ────
  emailOrRut: string = '';
  password: string = '';

  // ── Variables del formulario Paso 2 (código OTP) ─────────────────
  codigoOtp: string = '';
  /** true cuando el backend solicitó el segundo factor */
  paso2FA: boolean = false;
  /** Correo resuelto para el segundo factor */
  emailParaOtp: string = '';
  /** Nombre del usuario para mostrar en el mensaje del paso 2 */
  nombreUsuario: string = '';
  /** Segundos restantes antes de que el OTP expire (5 minutos) */
  segundosRestantes: number = 300;
  private countdownInterval: any = null;

  // ── Estado general ────────────────────────────────────────────────
  mensajeError: string = '';
  cargando: boolean = false;

  // Roles que requieren segundo factor de autenticación (Seguridad total institucional y datos sensibles del paciente)
  private readonly ROLES_CON_2FA = [
    'ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR',
    'ROLE_MEDICO', 'MEDICO', 'Médico', 'ROLE_DOCTOR',
    'ROLE_ENFERMERA', 'ENFERMERA', 'Enfermera', 'ROLE_TENS',
    'ROLE_FARMACEUTICO', 'FARMACEUTICO', 'Farmacia', 'ROLE_FARMACIA',
    'ROLE_PACIENTE', 'PACIENTE', 'Paciente'
  ];

  // Mapeo de respaldo RUT → email institucional / paciente
  private readonly RUT_A_EMAIL: { [key: string]: string } = {
    '12345678-9': 'admin@rednorte.cl',
    '98765432-1': 'medico@rednorte.cl',
    '15444333-2': 'roberto.silva@rednorte.cl',
    '14555666-7': 'maria.paz@rednorte.cl',
    '13777888-9': 'fernando.castro@rednorte.cl',
    '16987654-3': 'enfermera@rednorte.cl',
    '18765432-1': 'admision@rednorte.cl',
    '19888777-6': 'farmacia@rednorte.cl',
    '16890123-K': 'lab@rednorte.cl',
    '16.890.123-K': 'lab@rednorte.cl',
    '18999888-7': 'camilo.nunez@icloud.com',
    '17666555-4': 'artemions@gmail.com',
    '20555444-0': 'sa.villanueva@duocuc.cl',
    '19333222-6': 'juliosoto2011@gmail.com',
    '19.333.222-6': 'juliosoto2011@gmail.com',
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

  // ── PASO 1: Login con Firebase ────────────────────────────────────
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

    // 1. Resolver RUT a email si corresponde
    let emailParaFirebase = inputLimpio;
    if (!inputLimpio.includes('@')) {
      if (this.RUT_A_EMAIL[inputLimpio]) {
        emailParaFirebase = this.RUT_A_EMAIL[inputLimpio];
      } else {
        try {
          const resp = await firstValueFrom(
            this.http.get<{ email: string; nombre?: string }>(
              `${environment.apiUrl}/auth/resolver-rut/${encodeURIComponent(inputLimpio)}`
            )
          );
          if (resp && resp.email) {
            emailParaFirebase = resp.email;
            if (resp.nombre) this.nombreUsuario = resp.nombre;
          } else {
            throw new Error('RUT no encontrado');
          }
        } catch {
          // Si resolver-rut requiere autenticación (SEC-05), autenticar directamente contra /api/auth/login por RUT
          try {
            const respRut = await firstValueFrom(
              this.http.post<any>(`${environment.apiUrl}/auth/login`, {
                rut: inputLimpio,
                contrasena: this.password
              })
            );
            if (respRut && respRut.token) {
              this.cargando = false;
              this.completarSesion(respRut, respRut.token);
              return;
            }
          } catch {
            // Cae al mensaje unificado inferior
          }
          this.cargando = false;
          this.mensajeError = 'Credenciales inválidas o cuenta inactiva.';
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

      // 4. Consultar roles al backend para determinar si necesita 2FA
      this.http.post<any>(`${environment.apiUrl}/auth/firebase-login`, {
        idToken,
        email: firebaseUser.email
      }).subscribe({
        next: async (respuesta) => {
          this.cargando = false;
          const rolesUsuario: string[] = respuesta.roles || [];
          const necesita2FA = rolesUsuario.some(r => this.ROLES_CON_2FA.includes(r));

          if (necesita2FA) {
            // 5a. Requiere segundo factor: solicitar OTP al backend
            this.emailParaOtp     = firebaseUser.email!;
            this.nombreUsuario    = respuesta.nombre || this.nombreUsuario || 'Funcionario';

            try {
              await firstValueFrom(
                this.http.post(`${environment.apiUrl}/auth/solicitar-otp`, {
                  email:  this.emailParaOtp,
                  nombre: this.nombreUsuario
                })
              );
              // Mostrar el formulario del segundo paso
              this.paso2FA = true;
              this.iniciarCuentaRegresiva();
              this.cdr.detectChanges();
            } catch (otpErr) {
              this.mensajeError = 'No se pudo enviar el código de verificación. Intenta nuevamente.';
              this.cdr.detectChanges();
            }

          } else {
            // 5b. No requiere 2FA: completar sesión directamente
            this.completarSesion(respuesta, idToken);
          }
        },
        error: (error) => {
          this.cargando = false;
          this.mensajeError = error.error?.mensaje || 'Error al sincronizar credenciales con el servidor.';
          this.cdr.detectChanges();
        }
      });

    } catch (firebaseError: any) {
      // Fallback institucional directo contra el Backend JWT (ej: usuario semilla lab@rednorte.cl)
      try {
        const respDirecta = await firstValueFrom(
          this.http.post<any>(`${environment.apiUrl}/auth/login`, {
            email: emailParaFirebase,
            contrasena: this.password
          })
        );
        if (respDirecta && respDirecta.token) {
          this.cargando = false;
          this.completarSesion(respDirecta, respDirecta.token);
          return;
        }
      } catch {
        // Continuar con manejo de error normal
      }

      this.cargando = false;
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

  // ── PASO 2: Verificar código OTP ─────────────────────────────────
  async verificarCodigo() {
    this.mensajeError = '';

    if (!this.codigoOtp || this.codigoOtp.trim().length !== 6) {
      this.mensajeError = 'El código debe tener exactamente 6 dígitos.';
      this.cdr.detectChanges();
      return;
    }

    this.cargando = true;
    this.cdr.detectChanges();

    try {
      const respuesta = await firstValueFrom(
        this.http.post<any>(`${environment.apiUrl}/auth/verificar-otp`, {
          email:  this.emailParaOtp,
          codigo: this.codigoOtp.trim()
        })
      );

      this.detenerCuentaRegresiva();
      this.completarSesion(respuesta, respuesta.token);

    } catch (error: any) {
      this.cargando = false;
      this.mensajeError = error.error?.mensaje || 'Código incorrecto o expirado. Solicita uno nuevo.';
      this.codigoOtp = '';
      this.cdr.detectChanges();
    }
  }

  // ── Reenviar OTP ──────────────────────────────────────────────────
  async reenviarCodigo() {
    this.mensajeError = '';
    this.codigoOtp = '';
    this.cargando = true;
    this.cdr.detectChanges();

    try {
      await firstValueFrom(
        this.http.post(`${environment.apiUrl}/auth/solicitar-otp`, {
          email:  this.emailParaOtp,
          nombre: this.nombreUsuario
        })
      );
      this.cargando = false;
      this.segundosRestantes = 300;
      this.iniciarCuentaRegresiva();
      this.cdr.detectChanges();
    } catch {
      this.cargando = false;
      this.mensajeError = 'No se pudo reenviar el código. Intenta nuevamente.';
      this.cdr.detectChanges();
    }
  }

  // ── Helpers internos ──────────────────────────────────────────────

  /** Guarda la sesión en localStorage y redirige al Dashboard */
  private completarSesion(respuesta: any, tokenFallback: string) {
    const rolesUsuario: string[] = respuesta.roles || [];
    let portalDestino = 'Médico';

    if (rolesUsuario.some(r => ['ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR'].includes(r))) {
      portalDestino = 'Administrador';
    } else if (rolesUsuario.some(r => ['ROLE_ADMISION', 'ADMISION', 'Admisión', 'ROLE_RECEPCION'].includes(r))) {
      portalDestino = 'Admisión';
    } else if (rolesUsuario.some(r => ['ROLE_ENFERMERA', 'ENFERMERA', 'Enfermera'].includes(r))) {
      portalDestino = 'Enfermera';
    } else if (rolesUsuario.some(r => ['ROLE_FARMACEUTICO', 'FARMACEUTICO', 'Farmacia', 'ROLE_FARMACIA'].includes(r))) {
      portalDestino = 'Farmacia';
    } else if (rolesUsuario.some(r => ['ROLE_LABORATORIO', 'LABORATORIO', 'Laboratorio'].includes(r))) {
      portalDestino = 'Laboratorio';
    } else if (rolesUsuario.some(r => ['ROLE_MEDICO', 'MEDICO', 'Médico', 'ROLE_DOCTOR'].includes(r))) {
      portalDestino = 'Médico';
    } else if (rolesUsuario.some(r => ['ROLE_PACIENTE', 'PACIENTE', 'Paciente'].includes(r))) {
      portalDestino = 'Paciente';
    }

    const tokenFinal = respuesta.token || tokenFallback;
    localStorage.setItem('token_clinica', tokenFinal);
    localStorage.setItem('portalSeleccionado', portalDestino);
    localStorage.setItem('user_roles', JSON.stringify(rolesUsuario));
    if (respuesta.nombre) localStorage.setItem('nombre_usuario', respuesta.nombre);
    if (respuesta.email) localStorage.setItem('user_email', respuesta.email);

    this.router.navigate(['/dashboard']);
    this.cdr.detectChanges();
  }

  /** Formatea los segundos restantes como MM:SS */
  get tiempoRestante(): string {
    const min = Math.floor(this.segundosRestantes / 60).toString().padStart(2, '0');
    const seg = (this.segundosRestantes % 60).toString().padStart(2, '0');
    return `${min}:${seg}`;
  }

  private iniciarCuentaRegresiva() {
    this.detenerCuentaRegresiva();
    this.countdownInterval = setInterval(() => {
      if (this.segundosRestantes > 0) {
        this.segundosRestantes--;
        this.cdr.detectChanges();
      } else {
        this.detenerCuentaRegresiva();
      }
    }, 1000);
  }

  private detenerCuentaRegresiva() {
    if (this.countdownInterval) {
      clearInterval(this.countdownInterval);
      this.countdownInterval = null;
    }
  }
}
