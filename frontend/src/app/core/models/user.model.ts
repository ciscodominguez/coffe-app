import { UserRole } from './auth.model';

export interface UserResponse {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  /** Solo números. Puede faltar en usuarios creados antes de la V20 (se completa desde Equipo). */
  dni: string | null;
  role: string;
  isActive: boolean;
  locationId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CreateUserInput {
  email: string;
  password: string;
  firstName: string;
  lastName: string;
  dni: string;
  role: UserRole;
  locationId?: string;
}

export interface UpdateUserInput {
  email?: string;
  firstName?: string;
  lastName?: string;
  dni?: string;
  role?: UserRole;
  locationId?: string;
  password?: string;
  isActive?: boolean;
}
