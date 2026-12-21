package vn.brightpath.booking;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class BrightPathApplication {

    static {
        // Instants are stored as UTC. Dates and times of day (a lesson at 15:00) are local wall-clock values and
        // must never be shifted by the machine's zone, so the JVM runs in UTC and the centre's zone lives in CentreProperties.
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
    }

    public static void main(String[] args) {
        SpringApplication.run(BrightPathApplication.class, args);
    }
}
