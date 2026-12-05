import { HttpClient, HttpErrorResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { authInterceptor } from './auth.interceptor';

describe('authInterceptor', () => {
  let token: string | null;
  let logout: ReturnType<typeof vi.fn>;
  let navigate: ReturnType<typeof vi.fn>;
  let router: { navigate: ReturnType<typeof vi.fn>; url: string };
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    token = 'token-de-prueba';
    logout = vi.fn();
    navigate = vi.fn().mockResolvedValue(true);
    router = { navigate, url: '/' };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { getAccessToken: () => token, logout } },
        { provide: Router, useValue: router },
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  /** Hace un GET y devuelve el error que llegó a quien llamó (o null si salió bien). */
  function get(url: string): { error: HttpErrorResponse | null } {
    const result: { error: HttpErrorResponse | null } = { error: null };
    http.get(url).subscribe({ error: (error: HttpErrorResponse) => (result.error = error) });
    return result;
  }

  it('agrega el Bearer con el token de la sesión', () => {
    get('/api/orders');

    const req = backend.expectOne('/api/orders');
    expect(req.request.headers.get('Authorization')).toBe('Bearer token-de-prueba');
    req.flush([]);
  });

  it('sin sesión no agrega el header', () => {
    token = null;
    get('/api/legal/terms');

    const req = backend.expectOne('/api/legal/terms');
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush({});
  });

  it('ante un 401 cierra la sesión y lleva a /login con sesion=cerrada', () => {
    const result = get('/api/orders');

    backend.expectOne('/api/orders').flush({ message: 'Token vencido' }, { status: 401, statusText: 'Unauthorized' });

    expect(logout).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith(['/login'], { queryParams: { sesion: 'cerrada' }, state: undefined });
    expect(result.error?.status).toBe(401);
  });

  it('si el 401 es por café suspendido, lleva a /login con sesion=bloqueada y el motivo', () => {
    get('/api/orders');

    const message = 'Tu café está suspendido. Llamá a soporte.';
    backend.expectOne('/api/orders').flush({ message }, { status: 401, statusText: 'Unauthorized' });

    expect(logout).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith(['/login'], {
      queryParams: { sesion: 'bloqueada' },
      state: { notice: message },
    });
  });

  it('un 401 del propio login (contraseña mal) no cierra sesión ni redirige', () => {
    const result = get('/api/auth/login');

    backend.expectOne('/api/auth/login').flush({ message: 'Credenciales inválidas' }, { status: 401, statusText: 'Unauthorized' });

    expect(logout).not.toHaveBeenCalled();
    expect(navigate).not.toHaveBeenCalled();
    expect(result.error?.status).toBe(401);
  });

  it('un 401 sin sesión abierta no cierra nada', () => {
    token = null;
    get('/api/orders');

    backend.expectOne('/api/orders').flush({}, { status: 401, statusText: 'Unauthorized' });

    expect(logout).not.toHaveBeenCalled();
    expect(navigate).not.toHaveBeenCalled();
  });

  it('otros errores (ej. 500) pasan sin cerrar la sesión', () => {
    const result = get('/api/orders');

    backend.expectOne('/api/orders').flush({}, { status: 500, statusText: 'Server Error' });

    expect(logout).not.toHaveBeenCalled();
    expect(result.error?.status).toBe(500);
  });

  it('un 402 lleva a Suscripción sin cerrar la sesión, salvo que ya esté ahí', () => {
    get('/api/orders');
    backend.expectOne('/api/orders').flush({}, { status: 402, statusText: 'Payment Required' });

    expect(logout).not.toHaveBeenCalled();
    expect(navigate).toHaveBeenCalledWith(['/suscripcion']);

    navigate.mockClear();
    router.url = '/suscripcion';
    get('/api/subscription');
    backend.expectOne('/api/subscription').flush({}, { status: 402, statusText: 'Payment Required' });

    expect(navigate).not.toHaveBeenCalled();
  });
});
