package server.scheduling;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import server.executions.CommandExecutionRepository;
import server.executions.ExecutionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Component
public class ExecutionDailyStatsTask {

    private static final Logger log = LoggerFactory.getLogger(ExecutionDailyStatsTask.class);

    private final CommandExecutionRepository executionRepository;
    private final ExecutionDailyStatsRepository statsRepository;
    private final Clock clock;

    public ExecutionDailyStatsTask(CommandExecutionRepository executionRepository,
                                   ExecutionDailyStatsRepository statsRepository,
                                   Clock clock) {
        this.executionRepository = executionRepository;
        this.statsRepository = statsRepository;
        this.clock = clock;
    }

    @Scheduled(cron = "${smarthome.scheduling.daily-stats.cron:0 0 3 * * *}", zone = "Europe/Kyiv")
    @SchedulerLock(name = "ExecutionDailyStats", lockAtLeastFor = "PT1M", lockAtMostFor = "PT10M")
    @Transactional
    public void aggregateYesterday() {
        ZoneId zone = ZoneId.of("Europe/Kyiv");
        LocalDate day = LocalDate.now(clock.withZone(zone)).minusDays(1);
        Instant from = day.atStartOfDay(zone).toInstant();
        Instant to = day.plusDays(1).atStartOfDay(zone).toInstant();
        for (ExecutionStatus status : List.of(ExecutionStatus.SUCCESS, ExecutionStatus.FAILED)) {
            long total = executionRepository.countByStatusAndRequestedAtBetween(status, from, to);
            ExecutionDailyStats stats = statsRepository.findByStatDateAndStatus(day, status)
                    .orElseGet(() -> new ExecutionDailyStats(day, status));
            stats.setTotal(total);
            statsRepository.save(stats);
        }
        log.info("Добову статистику за {} збережено", day);
    }
}
