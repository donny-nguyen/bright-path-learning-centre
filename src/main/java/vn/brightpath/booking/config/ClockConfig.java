package vn.brightpath.booking.config;

import java.time.Clock;
import java.time.OffsetDateTime;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    /** A fixed clock inside the seed week, unless bright-path.now is blank, in which case the real clock is used. */
    @Bean
    Clock clock(CentreProperties props) {
        if (props.now() == null || props.now().isBlank()) {
            return Clock.system(props.zone());
        }
        return Clock.fixed(OffsetDateTime.parse(props.now()).toInstant(), props.zone());
    }
}
