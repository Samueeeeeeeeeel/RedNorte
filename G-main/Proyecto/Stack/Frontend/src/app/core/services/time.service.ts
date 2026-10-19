import { Injectable, signal, computed, OnDestroy } from '@angular/core';

export interface ClockState {
  time: string;
  date: string;
  dateFull: string;
  seconds: string;
  ampm: string;
  timezone: string;
  timezoneLabel: string;
  utcOffset: string;
  isUtc: boolean;
}

@Injectable({
  providedIn: 'root'
})
export class TimeService implements OnDestroy {
  // Zona horaria estándar del sistema hospitalario RedNorte (Sincronizado con Backend)
  private readonly DEFAULT_TIMEZONE = 'America/Santiago';
  private timerId: any = null;

  // Signal con la estampa de tiempo actual en milisegundos
  public readonly now = signal<Date>(new Date());
  
  // Signal para alternar visualización entre Hora Oficial RedNorte (CLT) y UTC Universal
  public readonly isUtcMode = signal<boolean>(false);

  // Computado reactivo con todos los datos formateados
  public readonly clockState = computed<ClockState>(() => {
    const date = this.now();
    const isUtc = this.isUtcMode();
    const timeZone = isUtc ? 'UTC' : this.DEFAULT_TIMEZONE;

    // Formateador de Hora: Minuto: Segundo (24 horas)
    const timeFormatter = new Intl.DateTimeFormat('es-CL', {
      timeZone,
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hour12: false
    });

    // Formateador de Fecha Corta: ej. "Mié, 07 Oct 2026"
    const dateFormatter = new Intl.DateTimeFormat('es-CL', {
      timeZone,
      weekday: 'short',
      day: '2-digit',
      month: 'short',
      year: 'numeric'
    });

    // Formateador de Fecha Larga Completa: ej. "Miércoles, 07 de Octubre de 2026"
    const dateFullFormatter = new Intl.DateTimeFormat('es-CL', {
      timeZone,
      weekday: 'long',
      day: '2-digit',
      month: 'long',
      year: 'numeric'
    });

    const timeParts = timeFormatter.formatToParts(date);
    const hour = timeParts.find(p => p.type === 'hour')?.value || '00';
    const minute = timeParts.find(p => p.type === 'minute')?.value || '00';
    const second = timeParts.find(p => p.type === 'second')?.value || '00';

    const rawDateStr = dateFormatter.format(date);
    // Capitalizar primera letra de cada palabra clave
    const formattedDate = rawDateStr.charAt(0).toUpperCase() + rawDateStr.slice(1);

    const rawDateFullStr = dateFullFormatter.format(date);
    const formattedDateFull = rawDateFullStr.charAt(0).toUpperCase() + rawDateFullStr.slice(1);

    const timezoneLabel = isUtc ? 'UTC' : 'CLT';
    const utcOffset = isUtc ? 'UTC+0' : 'UTC-3';

    return {
      time: `${hour}:${minute}:${second}`,
      date: formattedDate,
      dateFull: formattedDateFull,
      seconds: second,
      ampm: parseInt(hour, 10) >= 12 ? 'PM' : 'AM',
      timezone: timeZone,
      timezoneLabel,
      utcOffset,
      isUtc
    };
  });

  constructor() {
    this.startClock();
  }

  private startClock(): void {
    if (typeof window !== 'undefined') {
      this.timerId = setInterval(() => {
        this.now.set(new Date());
      }, 1000);
    }
  }

  public toggleUtcMode(): void {
    this.isUtcMode.update((mode: boolean) => !mode);
  }

  public setUtcMode(enabled: boolean): void {
    this.isUtcMode.set(enabled);
  }

  ngOnDestroy(): void {
    if (this.timerId) {
      clearInterval(this.timerId);
    }
  }
}
