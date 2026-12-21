package pt.ua.tqs.flexmotion_cycles.data;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;

public interface StationRepository extends JpaRepository<Station, Long> {

    List<Station> findByType(StationType type);

    List<Station> findAllByOrderByNameAsc();

    /** The stations of this type by name, with their technicians loaded (US-17). */
    @EntityGraph(attributePaths = "technicians")
    List<Station> findWithTechniciansByTypeOrderByNameAsc(StationType type);

    /** A station with its technicians loaded, to show or change them (US-17). */
    @EntityGraph(attributePaths = "technicians")
    Optional<Station> findWithTechniciansById(Long id);
}