import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { TimeService } from '../../services/time.service';

@Component({
  selector: 'app-universal-clock',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './universal-clock.component.html',
  styleUrl: './universal-clock.component.scss'
})
export class UniversalClockComponent {
  public timeService = inject(TimeService);
  public showDetails = false;

  get clock() {
    return this.timeService.clockState();
  }

  public toggleDetails(): void {
    this.showDetails = !this.showDetails;
  }

  public toggleTz(): void {
    this.timeService.toggleUtcMode();
  }
}
