package pt.ua.tqs.flexmotion_cycles.data;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;

public interface SupportNeedRepository extends JpaRepository<SupportNeed, Long> {

    /** Names are unique whatever their case: "Help" and "help" are the same need. */
    boolean existsByNameIgnoreCase(String name);

    List<SupportNeed> findAllByOrderByNameAsc();
}
