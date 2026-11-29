import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';

export const authGuard: CanActivateFn = () => {
  const router = inject(Router);
  if (typeof localStorage !== 'undefined') {
    const token = localStorage.getItem('token_clinica');
    if (token && token.trim().length > 10) {
      return true;
    }
  }
  return router.createUrlTree(['/login']);
};
