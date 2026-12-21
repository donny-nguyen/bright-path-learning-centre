package vn.brightpath.booking.config;

import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** The centre's tunable facts. Opening hours are configuration because the brief only says "mid-morning to mid-evening". */
@ConfigurationProperties("bright-path")
public record CentreProperties(
        ZoneId zone,
        String now,
        LocalTime openingStart,
        LocalTime openingEnd,
        int maxLessonsPerTutorPerDay,
        LocalTime cutoffTime,
        boolean seedOnStartup) {
}
