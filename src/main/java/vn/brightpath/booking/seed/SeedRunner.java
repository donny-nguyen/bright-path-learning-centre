package vn.brightpath.booking.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import vn.brightpath.booking.config.CentreProperties;

/** On startup, loads the export if the database has no bookings yet. Safe to restart: it never loads twice. */
@Component
public class SeedRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedRunner.class);

    private final SeedService seed;
    private final CentreProperties props;

    public SeedRunner(SeedService seed, CentreProperties props) {
        this.seed = seed;
        this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.seedOnStartup()) return;
        if (!seed.isEmpty()) {
            log.info("Seed skipped: the database already has bookings");
            return;
        }
        var result = seed.load();
        log.info("Loaded {} tutors and {} bookings from the export", result.tutors(), result.bookings());
        log.info("{} bookings broke a rule when the centre ran them (loaded as they were, tagged): {}",
                result.violations().size(), result.violations());
    }
}
