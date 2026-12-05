package com.cofeapp.backend.user;

import com.cofeapp.backend.common.context.TenantContext;
import com.cofeapp.backend.common.exception.BadRequestException;
import com.cofeapp.backend.common.exception.ConflictException;
import com.cofeapp.backend.common.exception.ForbiddenException;
import com.cofeapp.backend.common.exception.NotFoundException;
import com.cofeapp.backend.domain.User;
import com.cofeapp.backend.domain.enums.UserRole;
import com.cofeapp.backend.location.LocationRepository;
import com.cofeapp.backend.user.dto.CreateUserRequest;
import com.cofeapp.backend.user.dto.UpdateUserRequest;
import com.cofeapp.backend.user.dto.UserResponse;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nótese que en ningún método de acá se pasa {@code businessId} a mano:
 * toda lectura/escritura pasa por {@code UserRepository}, cuyas queries
 * (derivadas o {@code @Query}/JPQL) quedan filtradas automáticamente por
 * el {@code @Filter} de Hibernate habilitado para la request (ver {@link
 * com.cofeapp.backend.common.tenant.TenantFilterInterceptor}) y cuyos
 * {@code save()} auto-asignan {@code businessId} vía {@code @PrePersist}
 * (ver {@link com.cofeapp.backend.common.tenant.TenantScopedEntity}). Este
 * service ni siquiera necesita saber cuál es el {@code businessId} actual
 * para quedar correctamente aislado.
 */
@Service
@RequiredArgsConstructor
public class UserService {

  private static final String DNI_TAKEN = "Ya hay un usuario con ese DNI.";

  private final UserRepository userRepository;
  private final LocationRepository locationRepository;
  private final PasswordEncoder passwordEncoder;
  private final TenantContext tenantContext;

  @Transactional
  public UserResponse create(CreateUserRequest request) {
    assertCanAssignRole(request.getRole(), null);
    assertLocationExists(request.getLocationId());
    if (userRepository.existsByDni(request.getDni())) {
      throw new ConflictException(DNI_TAKEN);
    }

    User user = new User();
    user.setEmail(request.getEmail().trim().toLowerCase());
    user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
    user.setFirstName(request.getFirstName().strip());
    user.setLastName(request.getLastName().strip());
    user.setDni(request.getDni());
    user.setRole(request.getRole());
    user.setLocationId(request.getLocationId());

    try {
      return UserResponse.from(userRepository.saveAndFlush(user));
    } catch (DataIntegrityViolationException ex) {
      throw duplicateConflict(ex);
    }
  }

  public List<UserResponse> findAll(boolean includeInactive) {
    List<User> users =
        includeInactive
            ? userRepository.findAllByOrderByCreatedAtAsc()
            : userRepository.findAllByIsActiveTrueOrderByCreatedAtAsc();
    return users.stream().map(UserResponse::from).toList();
  }

  public UserResponse findOne(String id) {
    return UserResponse.from(findOneOrThrow(id));
  }

  @Transactional
  public UserResponse update(String id, UpdateUserRequest request) {
    User existing = findOneOrThrow(id);
    boolean isSelf = existing.getId().equals(tenantContext.getUserId());
    boolean roleChanges = request.getRole() != null && request.getRole() != existing.getRole();
    boolean locationChanges =
        request.getLocationId() != null && !Objects.equals(request.getLocationId(), existing.getLocationId());
    boolean deactivates = Boolean.FALSE.equals(request.getIsActive()) && Boolean.TRUE.equals(existing.getIsActive());

    // Nadie se cambia su propio rol: un dueño que se baja a sí mismo puede
    // dejar el café sin dueño, y un ADMIN no se puede autopromover.
    if (isSelf && roleChanges) {
      throw new BadRequestException("No podés cambiar tu propio rol.");
    }

    // V9: cambiarle la contraseña a alguien o darlo de baja/alta es
    // "gestionarlo": un ADMIN no puede hacerlo sobre un OWNER/ADMIN (mismo
    // criterio que asignar esos roles).
    if (request.getPassword() != null || request.getIsActive() != null) {
      assertCanAssignRole(existing.getRole(), existing.getRole());
    }
    if (request.getRole() != null) {
      assertCanAssignRole(request.getRole(), existing.getRole());
    }

    // Antes que el chequeo de "uno mismo": si el único dueño se quiere dar
    // de baja, el motivo real es este y no el de la contraseña.
    if (existing.getRole() == UserRole.OWNER && (roleChanges || deactivates)) {
      assertNotLastActiveOwner();
    }

    assertLocationExists(request.getLocationId());
    if (request.getDni() != null && userRepository.existsByDniAndIdNot(request.getDni(), existing.getId())) {
      throw new ConflictException(DNI_TAKEN);
    }

    // La propia contraseña se cambia con POST /auth/change-password (pide la
    // actual) y uno no se da de baja a sí mismo: nada de eso va por acá.
    if (isSelf && (request.getPassword() != null || request.getIsActive() != null)) {
      throw new ForbiddenException("Tu propia contraseña se cambia desde \"Mi cuenta\".");
    }

    if (request.getEmail() != null) existing.setEmail(request.getEmail().trim().toLowerCase());
    if (request.getFirstName() != null) existing.setFirstName(request.getFirstName().strip());
    if (request.getLastName() != null) existing.setLastName(request.getLastName().strip());
    if (request.getDni() != null) existing.setDni(request.getDni());
    if (request.getRole() != null) existing.setRole(request.getRole());
    if (request.getLocationId() != null) existing.setLocationId(request.getLocationId());
    // El rol y el local viajan dentro del token: si cambian, los tokens que
    // ya tiene dejan de servir y tiene que volver a entrar. Si no, un ADMIN
    // al que se le baja el rol seguiría siendo ADMIN hasta que le venza el
    // token (8 h). Mismo mecanismo que al cambiar la contraseña.
    if (roleChanges || locationChanges) existing.revokeSessions();
    if (request.getIsActive() != null) {
      if (Boolean.FALSE.equals(request.getIsActive())) existing.revokeSessions(); // V9: afuera al instante.
      existing.setIsActive(request.getIsActive());
    }
    if (request.getPassword() != null) {
      existing.setPasswordHash(passwordEncoder.encode(request.getPassword()));
      existing.revokeSessions(); // V9: tiene que volver a entrar con la contraseña nueva.
    }

    try {
      return UserResponse.from(userRepository.saveAndFlush(existing));
    } catch (DataIntegrityViolationException ex) {
      throw duplicateConflict(ex);
    }
  }

  /**
   * Baja lógica: un {@code User} nunca se borra físicamente porque
   * {@code Order.createdBy} lo referencia con {@code ON DELETE RESTRICT}
   * (Etapa 2) — un mesero que ya generó pedidos no puede desaparecer de la
   * base sin romper el historial de ventas.
   */
  @Transactional
  public UserResponse deactivate(String id) {
    User existing = findOneOrThrow(id);

    if (existing.getId().equals(tenantContext.getUserId())) {
      throw new ForbiddenException("No podés desactivar tu propio usuario.");
    }

    assertCanAssignRole(existing.getRole(), existing.getRole());
    if (existing.getRole() == UserRole.OWNER && Boolean.TRUE.equals(existing.getIsActive())) {
      assertNotLastActiveOwner();
    }
    existing.setIsActive(false);
    existing.revokeSessions(); // V9: sale de la app al instante, no cuando le vence el token.
    return UserResponse.from(userRepository.save(existing));
  }

  private User findOneOrThrow(String id) {
    // findByIdScoped (JPQL), no findById: ver TenantScopedEntity/
    // TenantSafeRepositoryImpl — es lo que hace que pedir el id de un
    // usuario de OTRO negocio dé "no encontrado" en vez de sus datos.
    return userRepository
        .findByIdScoped(id)
        .orElseThrow(() -> new NotFoundException("No se encontró el usuario " + id + "."));
  }

  /**
   * El chequeo previo (existsByDni) cubre el caso normal; esto cubre la
   * carrera de dos altas simultáneas con el mismo DNI, donde lo que salta es
   * el UNIQUE de la V20. Cualquier otro choque sigue siendo el del email.
   */
  private static ConflictException duplicateConflict(DataIntegrityViolationException ex) {
    String detail = String.valueOf(ex.getMostSpecificCause().getMessage());
    if (detail.contains("uq_users_business_dni")) {
      return new ConflictException(DNI_TAKEN);
    }
    return new ConflictException("Ya existe un usuario registrado con ese email.");
  }

  /**
   * El local tiene que existir y ser de ESTE café. Sin esto, un id inventado
   * hacía saltar la clave foránea y el usuario veía "Ya existe un usuario
   * con ese email" (mentira), y un local de otro café se aceptaba.
   * {@code findByIdScoped} ya filtra por café, así que el local ajeno
   * también da "no existe" y no revela nada del otro negocio.
   */
  private void assertLocationExists(String locationId) {
    if (locationId == null) return;
    locationRepository.findByIdScoped(locationId).orElseThrow(() -> new NotFoundException("No existe ese local."));
  }

  /**
   * El café nunca se queda sin un OWNER activo: es el único que puede
   * gestionar a los demás dueños/admins y la suscripción. Se llama solo
   * cuando el usuario que se está tocando es un OWNER activo que deja de
   * serlo (cambio de rol o baja), así que si el contador da 1, es él.
   */
  private void assertNotLastActiveOwner() {
    if (userRepository.countByRoleAndIsActiveTrue(UserRole.OWNER) <= 1) {
      throw new ConflictException("El café tiene que tener al menos un dueño activo.");
    }
  }

  /**
   * Solo un OWNER puede otorgar o modificar el rol OWNER/ADMIN. Un ADMIN
   * puede gestionar SUPERVISOR, WAITER y KITCHEN, pero no puede crear ni
   * editar otro OWNER/ADMIN — evita que un ADMIN se autopromueva
   * indirectamente a través de otra cuenta.
   */
  private void assertCanAssignRole(UserRole targetRole, UserRole currentRole) {
    UserRole actingRole = UserRole.valueOf(tenantContext.getRole());

    if (actingRole == UserRole.OWNER) return;

    if (actingRole == UserRole.ADMIN) {
      boolean targetRestricted = targetRole == UserRole.OWNER || targetRole == UserRole.ADMIN;
      boolean currentRestricted = currentRole == UserRole.OWNER || currentRole == UserRole.ADMIN;
      if (targetRestricted || currentRestricted) {
        throw new ForbiddenException("Un ADMIN no puede asignar ni modificar los roles OWNER o ADMIN.");
      }
      return;
    }

    throw new ForbiddenException("No tenés permisos para gestionar usuarios.");
  }
}
