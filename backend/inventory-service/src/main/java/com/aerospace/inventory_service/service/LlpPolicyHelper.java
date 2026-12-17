package com.aerospace.inventory_service.service;

import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.entity.StockSerial;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

public final class LlpPolicyHelper {

    private LlpPolicyHelper() {}

    public static BigDecimal remainingHours(Part part, StockSerial serial) {
        if (part == null || !part.isLifeLimited() || part.getLifeLimitHours() == null) return null;
        BigDecimal tsn = serial.getTsnHours() != null ? serial.getTsnHours() : BigDecimal.ZERO;
        return part.getLifeLimitHours().subtract(tsn);
    }

    public static Integer remainingCycles(Part part, StockSerial serial) {
        if (part == null || !part.isLifeLimited() || part.getLifeLimitCycles() == null) return null;
        int csn = serial.getCsnCycles() != null ? serial.getCsnCycles() : 0;
        return part.getLifeLimitCycles() - csn;
    }

    public static Long remainingDays(Part part, StockSerial serial) {
        if (part == null || !part.isLifeLimited() || part.getLifeLimitDays() == null) return null;
        LocalDateTime birth = serial.getManufacturedAt() != null ? serial.getManufacturedAt() : serial.getCreatedAt();
        if (birth == null) return null;
        LocalDateTime lifeEnd = birth.plusDays(part.getLifeLimitDays());
        return ChronoUnit.DAYS.between(LocalDateTime.now(), lifeEnd);
    }

    public static List<String> expiredReasons(Part part, StockSerial serial) {
        List<String> reasons = new ArrayList<>();
        if (part == null || !part.isLifeLimited()) return reasons;

        BigDecimal remH = remainingHours(part, serial);
        if (remH != null && remH.compareTo(BigDecimal.ZERO) <= 0) {
            reasons.add("TSN " + serial.getTsnHours() + "h >= limit " + part.getLifeLimitHours() + "h");
        }
        Integer remC = remainingCycles(part, serial);
        if (remC != null && remC <= 0) {
            reasons.add("CSN " + serial.getCsnCycles() + "c >= limit " + part.getLifeLimitCycles() + "c");
        }
        Long remD = remainingDays(part, serial);
        if (remD != null && remD <= 0) {
            reasons.add("Calendar life exceeded (limit " + part.getLifeLimitDays() + " days)");
        }
        return reasons;
    }

    public static boolean isLifeExpired(Part part, StockSerial serial) {
        return !expiredReasons(part, serial).isEmpty();
    }

    public static void assertLlpNotExpired(Part part, StockSerial serial) {
        List<String> reasons = expiredReasons(part, serial);
        if (!reasons.isEmpty()) {
            throw new IllegalStateException("LLP Hard Stop: Serial '" + serial.getSerialNumber()
                    + "' for part " + part.getSkuCode() + " has reached its life limit ("
                    + String.join("; ", reasons) + ") and cannot be issued or installed.");
        }
    }
}