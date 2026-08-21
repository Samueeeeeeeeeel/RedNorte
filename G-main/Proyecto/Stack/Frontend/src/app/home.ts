import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';

@Component({
  selector: 'app-home',
  imports: [CommonModule, FormsModule],
  templateUrl: './home.html',
  styleUrl: './home.scss'
})
export class Home {
  menuAbierto = false;
  loginMenuAbierto = false;
  dropdownAbierto = '';
  busqueda = '';
  slideActual = 0;
  filtroServicios = 'Todos';
  filtroBlog = 'Últimas agregadas';

  acciones = [
    { icono: '◷', titulo: 'Reservar hora', texto: 'Agenda con tu especialista.' },
    { icono: '⌁', titulo: 'Buscar profesional', texto: 'Encuentra al equipo adecuado.' },
    { icono: '▣', titulo: 'Resultados', texto: 'Revisa tus exámenes.' },
    { icono: '✚', titulo: 'Telemedicina', texto: 'Conéctate desde cualquier lugar.' },
    { icono: '⌂', titulo: 'Nuestros centros', texto: 'Conoce nuestra red.' },
    { icono: '✓', titulo: 'Mi atención', texto: 'Sigue tu proceso de salud.' }
  ];

  noticias = [
    { badge: 'Reconocimiento', titulo: 'RedNorte recibe distinción por innovación en salud', fecha: '12 de agosto de 2026', image: 'https://images.unsplash.com/photo-1576091160550-2173dba999ef?auto=format&fit=crop&w=900&q=85' },
    { badge: 'Comunidad', titulo: 'Nuevas formas de acompañar a nuestros pacientes', fecha: '06 de agosto de 2026', image: 'https://images.unsplash.com/photo-1538108149393-fbbd81895907?auto=format&fit=crop&w=900&q=85' }
  ];

  servicios = [
    { icono: '✚', categoria: 'Servicios clínicos', titulo: 'Atención médica', texto: 'Encuentra la atención que necesitas, cuando la necesitas.' },
    { icono: '⌁', categoria: 'Servicios clínicos', titulo: 'Especialidades', texto: 'Conoce a nuestros profesionales y sus áreas de experiencia.' },
    { icono: '⌂', categoria: 'Centros', titulo: 'Red de centros', texto: 'Elige el centro más cercano para tu próxima atención.' }
  ];

  articulos = [
    { categoria: 'Prevención', titulo: 'Pequeños hábitos para cuidar tu corazón cada día', meta: '15 ago 2026  |  5 min', texto: 'Consejos sencillos y prácticos para incorporar bienestar a tu rutina.', image: 'https://images.unsplash.com/photo-1505751172876-fa1923c5c528?auto=format&fit=crop&w=900&q=85' },
    { categoria: 'Bienestar', titulo: 'Cómo reconocer las señales de estrés', meta: '08 ago 2026  |  4 min', texto: 'Aprende a escuchar tu cuerpo y pedir apoyo a tiempo.', image: 'https://images.unsplash.com/photo-1499209974431-9dddcece7f88?auto=format&fit=crop&w=900&q=85' },
    { categoria: 'Vida saludable', titulo: 'Dormir mejor también es cuidar tu salud', meta: '01 ago 2026  |  6 min', texto: 'Una guía para construir una rutina de descanso reparadora.', image: 'https://images.unsplash.com/photo-1541781774459-bb2af2f05b55?auto=format&fit=crop&w=900&q=85' }
  ];

  slides = [
    {
      eyebrow: 'Atención que avanza contigo',
      title: 'Tu salud, siempre en buenas manos.',
      description: 'Encuentra orientación, especialistas y servicios de salud en un solo lugar.',
      image: 'https://images.unsplash.com/photo-1576091160399-112ba8d25d1d?auto=format&fit=crop&w=1200&q=85'
    },
    {
      eyebrow: 'Una red que te acompaña',
      title: 'Más cerca de lo que necesitas.',
      description: 'Conectamos personas y profesionales para hacer más simple cada paso de tu atención.',
      image: 'https://images.unsplash.com/photo-1551076805-e1869033e561?auto=format&fit=crop&w=1200&q=85'
    }
  ];

  constructor(private router: Router) {}

  irAAcceso() {
    this.loginMenuAbierto = !this.loginMenuAbierto;
    this.menuAbierto = false;
  }

  toggleMenu() { this.menuAbierto = !this.menuAbierto; }

  cerrarMenus() {
    this.menuAbierto = false;
    this.loginMenuAbierto = false;
  }

  toggleDropdown(nombre: string) {
    this.dropdownAbierto = this.dropdownAbierto === nombre ? '' : nombre;
  }

  siguienteSlide() { this.slideActual = (this.slideActual + 1) % this.slides.length; }

  seleccionarSlide(indice: number) { this.slideActual = indice; }

  serviciosFiltrados() {
    return this.filtroServicios === 'Todos' ? this.servicios : this.servicios.filter(servicio => servicio.categoria === this.filtroServicios);
  }

  irAlLogin(rol: string) {
    // Guardamos en la memoria del navegador qué opción eligió
    localStorage.setItem('portalSeleccionado', rol);
    this.router.navigate(['/login']);
  }
}