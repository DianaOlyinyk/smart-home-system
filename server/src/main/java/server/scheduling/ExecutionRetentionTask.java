package server.scheduling;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import server.executions.CommandExecutionRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Component
public class ExecutionRetentionTask {

    private static final Logger log = LoggerFactory.getLogger(ExecutionRetentionTask.class);

    private final CommandExecutionRepository repository;
    private final Clock clock;
    private final long retentionDays;

    public ExecutionRetentionTask(CommandExecutionRepository repository,
                                  Clock clock,
                                  @Value("${smarthome.scheduling.retention.days:30}") long retentionDays) {
        this.repository = repository;
        this.clock = clock;
        this.retentionDays = retentionDays;
    }

    @Scheduled(cron = "${smarthome.scheduling.retention.cron:0 30 3 * * *}", zone = "Europe/Kyiv")
    @SchedulerLock(name = "ExecutionRetention", lockAtLeastFor = "PT1M", lockAtMostFor = "PT30M")
    @Transactional
    public void purgeOldExecutions() {
        Instant cutoff = Instant.now(clock).minus(Duration.ofDays(retentionDays));
        int deleted = repository.deleteCompletedBefore(cutoff);
        log.info("Очищення: видалено {} виконань, завершених до {}", deleted, cutoff);
    }
}
