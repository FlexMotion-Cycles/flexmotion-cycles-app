package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

public final class GateEvidenceCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int SCALE = 2;

    private GateEvidenceCalculator() {
    }

    public static BigDecimal sum(List<BigDecimal> values) {
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal value : values) {
            if (value != null) {
                total = total.add(value);
            }
        }
        return total;
    }

    public static BigDecimal average(List<BigDecimal> values) {
        if (values.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = sum(values);
        return total.divide(BigDecimal.valueOf(values.size()), SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal percentage(BigDecimal part, BigDecimal whole) {
        if (whole.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal ratio = part.divide(whole, SCALE + 2, RoundingMode.HALF_UP);
        return ratio.multiply(HUNDRED).setScale(SCALE, RoundingMode.HALF_UP);
    }

    public static List<BigDecimal> aboveThreshold(List<BigDecimal> values, BigDecimal threshold) {
        List<BigDecimal> result = new ArrayList<>();
        for (BigDecimal value : values) {
            if (value != null && value.compareTo(threshold) > 0) {
                result.add(value);
            }
        }
        return result;
    }

    public static BigDecimal max(List<BigDecimal> values) {
        BigDecimal best = null;
        for (BigDecimal value : values) {
            if (value == null) {
                continue;
            }
            if (best == null || value.compareTo(best) > 0) {
                best = value;
            }
        }
        return best == null ? BigDecimal.ZERO : best;
    }

    public static BigDecimal clamp(BigDecimal value, BigDecimal min, BigDecimal max) {
        if (value.compareTo(min) < 0) {
            return min;
        }
        if (value.compareTo(max) > 0) {
            return max;
        }
        return value;
    }
}
