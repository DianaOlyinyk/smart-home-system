package server.scheduling;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import server.executions.ExecutionStatus;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "execution_daily_stats",
        uniqueConstraints = @UniqueConstraint(columnNames = {"stat_date", "status"}))
public class ExecutionDailyStats {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private LocalDate statDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExecutionStatus status;

    @Column(nullable = false)
    private long total;

    protected ExecutionDailyStats() {
    }

    public ExecutionDailyStats(LocalDate statDate, ExecutionStatus status) {
        this.statDate = statDate;
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public LocalDate getStatDate() {
        return statDate;
    }

    public ExecutionStatus getStatus() {
        return status;
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }
}
