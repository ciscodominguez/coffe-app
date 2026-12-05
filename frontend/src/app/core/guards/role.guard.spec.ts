import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot } from '@angular/router';
import { UserRole } from '../models/auth.model';
import { AuthService } from '../services/auth.service';
import { roleGuard } from './role.guard';

describe('roleGuard', () => {
  let currentUser: { role: UserRole } | null;
  let navigate: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    currentUser = null;
    navigate = vi.fn().mockResolvedValue(true);
    TestBed.configureTestingModule({
      providers: [
        { provide: AuthService, useValue: { user: () => currentUser } },
        { provide: Router, useValue: { navigate } },
      ],
    });
  });

  function run(allowedRoles: readonly UserRole[]): unknown {
    return TestBed.runInInjectionContext(() =>
      roleGuard(allowedRoles)({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
    );
  }

  it('deja pasar a un rol permitido', () => {
    currentUser = { role: 'ADMIN' };

    expect(run(['OWNER', 'ADMIN'])).toBe(true);
    expect(navigate).not.toHaveBeenCalled();
  });

  it('deja pasar cuando la ruta admite un solo rol y es ese', () => {
    currentUser = { role: 'KITCHEN' };

    expect(run(['KITCHEN'])).toBe(true);
  });

  it('a un rol que no está en la lista lo manda al inicio', () => {
    currentUser = { role: 'WAITER' };

    expect(run(['OWNER', 'ADMIN'])).toBe(false);
    expect(navigate).toHaveBeenCalledWith(['/']);
  });

  it('sin sesión lo manda al login', () => {
    currentUser = null;

    expect(run(['OWNER', 'ADMIN'])).toBe(false);
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });
});
