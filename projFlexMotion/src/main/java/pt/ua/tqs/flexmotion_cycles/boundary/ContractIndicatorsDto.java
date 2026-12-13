package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.LocalDate;

import pt.ua.tqs.flexmotion_cycles.services.BusinessIndicators;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalIndicators;

public record ContractIndicatorsDto(LocalDate from, LocalDate to, BusinessIndicatorsDto business,
        TechnicalIndicatorsDto technical) {

    static ContractIndicatorsDto from(LocalDate from, LocalDate to, BusinessIndicators business,
            TechnicalIndicators technical) {
        return new ContractIndicatorsDto(from, to, BusinessIndicatorsDto.from(business),
                TechnicalIndicatorsDto.from(technical));
    }
}
