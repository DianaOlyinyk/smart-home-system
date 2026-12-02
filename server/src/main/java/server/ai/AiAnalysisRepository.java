package server.ai;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AiAnalysisRepository extends JpaRepository<AiAnalysis, UUID> {
}
