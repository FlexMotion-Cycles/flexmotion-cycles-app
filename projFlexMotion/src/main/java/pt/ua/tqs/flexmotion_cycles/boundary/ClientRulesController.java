package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.RulesOfUseService;

/** Client back office: the rules of use set by the client manager (US-23, BR18). */
@RestController
@RequestMapping("/api/client")
public class ClientRulesController {

    private final RulesOfUseService rulesOfUseService;

    public ClientRulesController(RulesOfUseService rulesOfUseService) {
        this.rulesOfUseService = rulesOfUseService;
    }

    /** The maximum trip duration in force. */
    @GetMapping("/rules-of-use")
    public RulesOfUseDto currentRules() {
        return RulesOfUseDto.from(rulesOfUseService.currentRules());
    }

    /** Sets the maximum trip duration for trips started from now on. */
    @PutMapping("/rules-of-use")
    public RulesOfUseDto changeMaxTripDuration(
            @Valid @RequestBody MaxTripDurationRequest request) {
        return RulesOfUseDto.from(
                rulesOfUseService.changeMaxTripMinutes(request.maxTripMinutes()));
    }

    /** Every station with its dock capacity and allowed vehicle types. */
    @GetMapping("/stations")
    public List<StationRulesDto> stations() {
        return rulesOfUseService.stations().stream()
                .map(StationRulesDto::from)
                .toList();
    }

    /** Sets a station's dock capacity and allowed vehicle types. */
    @PutMapping("/stations/{id}/rules")
    public StationRulesDto changeStationRules(@PathVariable Long id,
            @Valid @RequestBody StationRulesRequest request) {
        return StationRulesDto.from(rulesOfUseService.changeStationRules(id,
                request.dockCapacity(), request.allowedTypes()));
    }
}
