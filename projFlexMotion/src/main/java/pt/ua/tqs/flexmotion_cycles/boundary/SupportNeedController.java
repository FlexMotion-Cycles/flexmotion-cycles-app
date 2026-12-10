package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import pt.ua.tqs.flexmotion_cycles.services.SupportNeedService;

/** Client back office: the support needs and the types each one gives access to (US-17). */
@RestController
@RequestMapping("/api/client/support-needs")
public class SupportNeedController {

    private final SupportNeedService supportNeedService;

    public SupportNeedController(SupportNeedService supportNeedService) {
        this.supportNeedService = supportNeedService;
    }

    @GetMapping
    public List<SupportNeedDto> list() {
        return supportNeedService.list().stream().map(SupportNeedDto::from).toList();
    }

    /** 201: a new support need for the given accessible types. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SupportNeedDto create(@Valid @RequestBody SupportNeedRequest request) {
        return SupportNeedDto.from(
                supportNeedService.create(request.name(), request.eligibleTypes()));
    }

    /** Sets the types a support need gives access to, for bookings made from now on. */
    @PutMapping("/{id}")
    public SupportNeedDto changeEligibleTypes(@PathVariable Long id,
            @Valid @RequestBody EligibleTypesRequest request) {
        return SupportNeedDto.from(
                supportNeedService.changeEligibleTypes(id, request.eligibleTypes()));
    }
}
