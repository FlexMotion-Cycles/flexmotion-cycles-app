package pt.ua.tqs.flexmotion_cycles.data;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.User;

public interface UserRepository extends JpaRepository<User, Long>{
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<User> findByEmailConfirmationToken(String emailConfirmationToken);

    /** The accounts with this role, by name (then email, for equal names). */
    List<User> findByRoleOrderByNameAscEmailAsc(Role role);

    /** Every account, by name (then email, for equal names). */
    List<User> findAllByOrderByNameAscEmailAsc();
}