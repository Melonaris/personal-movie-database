import { HttpErrorResponse, HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { tap } from 'rxjs';
import { SessionService } from '../services/session.service';

/** Shows every answer of the server to the `SessionService`: a 401, or the build the answer names. */
export const sessionInterceptor: HttpInterceptorFn = (req, next) => {
  const session = inject(SessionService);
  const look = (answer: HttpResponse<unknown> | HttpErrorResponse) =>
    answer.status === 401 ? session.ended() : session.answered(answer.headers.get('X-Build'));
  return next(req).pipe(
    tap({
      next: (event) => {
        if (event instanceof HttpResponse) look(event);
      },
      error: (error: unknown) => {
        if (error instanceof HttpErrorResponse) look(error);
      },
    }),
  );
};
