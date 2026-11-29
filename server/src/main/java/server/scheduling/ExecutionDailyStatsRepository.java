package server.scheduling;

import org.springframework.data.jpa.repository.JpaRepository;
import server.executions.ExecutionStatus;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface ExecutionDailyStatsRepository extends JpaRepository<ExecutionDailyStats, UUID> {

    Optional<ExecutionDailyStats> findByStatDateAndStatus(LocalDate statDate, ExecutionStatus status);
}
