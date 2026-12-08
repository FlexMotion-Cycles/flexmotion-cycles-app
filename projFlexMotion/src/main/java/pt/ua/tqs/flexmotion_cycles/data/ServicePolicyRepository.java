package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pt.ua.tqs.flexmotion_cycles.domain.ServicePolicy;

public interface ServicePolicyRepository extends JpaRepository<ServicePolicy, Long> {

    /** The policy in force at the given instant: the latest valid from it or before (BR18). */
    Optional<ServicePolicy> findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(
            Instant instant);
}
