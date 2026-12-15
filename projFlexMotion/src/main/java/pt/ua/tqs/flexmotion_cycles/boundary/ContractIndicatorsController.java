package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.ContractIndicatorsService;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalIndicatorsService;

@RestController
@RequestMapping("/api/client")
public class ContractIndicatorsController {

    private final ContractIndicatorsService contractIndicatorsService;
    private final TechnicalIndicatorsService technicalIndicatorsService;

    public ContractIndicatorsController(ContractIndicatorsService contractIndicatorsService,
            TechnicalIndicatorsService technicalIndicatorsService) {
        this.contractIndicatorsService = contractIndicatorsService;
        this.technicalIndicatorsService = technicalIndicatorsService;
    }

    @GetMapping("/indicators")
    public ContractIndicatorsDto indicators(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ContractIndicatorsDto.from(from, to,
                contractIndicatorsService.businessIndicators(from, to),
                technicalIndicatorsService.technicalIndicators(from, to));
    }
}
