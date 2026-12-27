package dev.durableflow.recovery;

import dev.durableflow.engine.EngineService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "durableflow.sweeper", havingValue = "true", matchIfMissing = true)
public class Sweeper {
    private final EngineService engine;

    public Sweeper(EngineService engine) { this.engine = engine; }

    @Scheduled(fixedDelay = 1000)
    void sweep() {
        while (engine.sweepOne()) { }
    }
}
